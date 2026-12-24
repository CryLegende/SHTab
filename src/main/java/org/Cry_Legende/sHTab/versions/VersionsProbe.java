package org.Cry_Legende.sHTab.versions;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

/**
 * Relevé de la plage de versions acceptées : un ping de statut (Server List Ping) vers le proxy, sur un fil à part,
 * toutes les N minutes. Un échec garde la dernière valeur connue ; une ligne de console seulement quand la plage change
 * ou quand la source devient injoignable (ou revient).
 */
public final class VersionsProbe {

    /** Réglages du relevé. */
    public record Options(String source, int intervalMinutes, int timeoutMillis, String fallbackMin, String fallbackMax) {
        /** Réglages du config.yml du jar, pour ce qui manque ou n'est pas lisible. */
        public static final Options DEFAULTS = new Options("127.0.0.1:25565", 5, 3000, "1.19.4", "26.4.1");
    }

    private final Consumer<String> info;
    private final Consumer<String> warning;
    private volatile VersionRange range;
    private volatile Options options;
    private volatile boolean reachable = true;
    private volatile boolean everRead;
    private ScheduledExecutorService executor;
    private ScheduledFuture<?> task;

    public VersionsProbe(Options options, Consumer<String> info, Consumer<String> warning) {
        this.info = info;
        this.warning = warning;
        this.options = options;
        this.range = fallback(options);
    }

    private static VersionRange fallback(Options o) {
        return new VersionRange(VersionRange.valid(o.fallbackMin(), Options.DEFAULTS.fallbackMin()),
                VersionRange.valid(o.fallbackMax(), Options.DEFAULTS.fallbackMax()));
    }

    /** Plage connue (celle du dernier relevé réussi, sinon la valeur de secours). */
    public VersionRange range() {
        return range;
    }

    /** Démarre le relevé (premier tout de suite), ou le reprogramme avec de nouveaux réglages. */
    public synchronized void start(Options o) {
        options = o;
        if (!everRead) {
            // Pas encore de relevé réussi : la valeur de secours suit le réglage
            range = fallback(o);
        }
        if (executor == null) {
            executor = Executors.newSingleThreadScheduledExecutor(r -> {
                Thread t = new Thread(r, "SHTab-versions");
                t.setDaemon(true);
                return t;
            });
        }
        if (task != null) {
            task.cancel(false);
        }
        long minutes = Math.max(1, o.intervalMinutes());
        task = executor.scheduleWithFixedDelay(this::poll, 0, minutes, TimeUnit.MINUTES);
    }

    public synchronized void stop() {
        if (executor != null) {
            executor.shutdownNow();
            executor = null;
            task = null;
        }
    }

    private void poll() {
        Options o = options;
        try {
            VersionRange read = query(o.source(), o.timeoutMillis());
            if (read == null) {
                failed(o, "aucun numéro de version dans sa réponse");
                return;
            }
            everRead = true;
            if (!reachable) {
                reachable = true;
                info.accept("Versions acceptées : " + o.source() + " répond de nouveau");
            }
            VersionRange before = range;
            if (!read.equals(before)) {
                range = read;
                info.accept("Versions acceptées : " + read.min() + " à " + read.max()
                        + (before == null ? "" : " (avant : " + before.min() + " à " + before.max() + ")"));
            }
        } catch (IOException | RuntimeException e) {
            failed(o, e.toString());
        }
    }

    private void failed(Options o, String why) {
        if (reachable) {
            reachable = false;
            warning.accept("Versions acceptées : pas de réponse utilisable de " + o.source() + " (" + why + "), dernière plage connue gardée : "
                    + range.min() + " à " + range.max());
        }
    }

    // ------------------------------------------------------------------ ping de statut

    /** Ping de statut de {@code host:port}, plage lue dans {@code version.name} ; null si le texte n'a pas de version. */
    public static VersionRange query(String source, int timeoutMillis) throws IOException {
        String host = source.trim();
        int port = 25565;
        int colon = host.lastIndexOf(':');
        if (colon > 0) {
            try {
                port = Integer.parseInt(host.substring(colon + 1));
            } catch (NumberFormatException e) {
                throw new IOException("port illisible dans « " + source + " »");
            }
            host = host.substring(0, colon);
        }
        try (Socket socket = new Socket()) {
            socket.connect(new InetSocketAddress(host, port), timeoutMillis);
            socket.setSoTimeout(timeoutMillis);
            DataOutputStream out = new DataOutputStream(socket.getOutputStream());
            DataInputStream in = new DataInputStream(socket.getInputStream());

            ByteArrayOutputStream handshake = new ByteArrayOutputStream();
            DataOutputStream h = new DataOutputStream(handshake);
            writeVarInt(h, 0x00);
            writeVarInt(h, 767);
            byte[] name = host.getBytes(StandardCharsets.UTF_8);
            writeVarInt(h, name.length);
            h.write(name);
            h.writeShort(port);
            writeVarInt(h, 1);
            writeVarInt(out, handshake.size());
            out.write(handshake.toByteArray());
            writeVarInt(out, 1);
            writeVarInt(out, 0x00);
            out.flush();

            int length = readVarInt(in);
            if (length < 2 || length > 1 << 20) {
                throw new IOException("réponse de " + length + " octets");
            }
            if (readVarInt(in) != 0x00) {
                throw new IOException("la réponse n'est pas un statut");
            }
            int size = readVarInt(in);
            if (size < 1 || size > 1 << 20) {
                throw new IOException("texte de statut de " + size + " octets");
            }
            byte[] json = new byte[size];
            in.readFully(json);
            return fromStatus(new String(json, StandardCharsets.UTF_8));
        }
    }

    /** Plage lue dans le JSON de statut ({@code version.name}) ; null sans numéro de version. */
    public static VersionRange fromStatus(String json) {
        try {
            JsonElement root = JsonParser.parseString(json);
            if (!root.isJsonObject()) {
                return null;
            }
            JsonElement version = root.getAsJsonObject().get("version");
            if (version == null || !version.isJsonObject()) {
                return null;
            }
            JsonObject v = version.getAsJsonObject();
            JsonElement name = v.get("name");
            return name == null || !name.isJsonPrimitive() ? null : VersionRange.parse(name.getAsString());
        } catch (RuntimeException e) {
            return null;
        }
    }

    private static void writeVarInt(DataOutputStream out, int value) throws IOException {
        while ((value & ~0x7F) != 0) {
            out.writeByte((value & 0x7F) | 0x80);
            value >>>= 7;
        }
        out.writeByte(value);
    }

    private static int readVarInt(DataInputStream in) throws IOException {
        int result = 0;
        for (int shift = 0; shift < 35; shift += 7) {
            int b = in.readUnsignedByte();
            result |= (b & 0x7F) << shift;
            if ((b & 0x80) == 0) {
                return result;
            }
        }
        throw new IOException("nombre trop long dans la réponse");
    }
}
