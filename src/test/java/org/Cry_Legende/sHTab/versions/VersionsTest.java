package org.Cry_Legende.sHTab.versions;

import org.Cry_Legende.sHTab.config.Settings;
import org.Cry_Legende.sHTab.config.SettingsLoader;
import org.Cry_Legende.sHTab.config.Yml;
import org.Cry_Legende.sHTab.engine.PlaceholderDef;
import org.junit.jupiter.api.Test;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

class VersionsTest {

    @Test
    void parsesProxyText() {
        VersionRange r = VersionRange.parse("§cSkyHand supporte 1.19.4 à 26.4.1");
        assertEquals(new VersionRange("1.19.4", "26.4.1"), r);
        assertEquals("1.19", r.minShort());
        assertEquals("26.4", r.maxShort());
    }

    @Test
    void ignoresColorCodesAndKeepsFirstAndLast() {
        assertEquals(new VersionRange("1.8", "26.4.1"), VersionRange.parse("§x§F§4§8§8§5§4Sky §71.8 §f1.12.2 §c26.4.1"));
        assertEquals(new VersionRange("1.21.4", "1.21.4"), VersionRange.parse("Paper 1.21.4"));
    }

    @Test
    void noVersionGivesNull() {
        assertNull(VersionRange.parse("SkyHand"));
        assertNull(VersionRange.parse(""));
        assertNull(VersionRange.parse(null));
        assertNull(VersionRange.parse("§c26 joueurs"));
    }

    @Test
    void shortForm() {
        assertEquals("26.4", VersionRange.shortForm("26.4"));
        assertEquals("1.21", VersionRange.shortForm("1.21.11"));
        assertEquals("26", VersionRange.shortForm("26"));
    }

    @Test
    void validatesFallbacks() {
        assertEquals("1.19.4", VersionRange.valid(" 1.19.4 ", "x"));
        assertEquals("x", VersionRange.valid("abc", "x"));
        assertEquals("x", VersionRange.valid(null, "x"));
    }

    @Test
    void readsStatusJson() {
        assertEquals(new VersionRange("1.19.4", "26.4.1"), VersionsProbe.fromStatus(
                "{\"version\":{\"name\":\"§cSkyHand supporte 1.19.4 à 26.4.1\",\"protocol\":767},\"players\":{\"max\":1,\"online\":0}}"));
        assertNull(VersionsProbe.fromStatus("{\"version\":{\"name\":\"SkyHand\"}}"));
        assertNull(VersionsProbe.fromStatus("{\"players\":{}}"));
        assertNull(VersionsProbe.fromStatus("pas du json"));
        assertNull(VersionsProbe.fromStatus("[1]"));
    }

    /** Faux serveur : un seul client, répond au ping de statut avec le JSON donné. */
    private static Thread fake(ServerSocket server, String json, String[] seenHost) {
        Thread t = new Thread(() -> {
            try (Socket s = server.accept()) {
                DataInputStream in = new DataInputStream(s.getInputStream());
                DataOutputStream out = new DataOutputStream(s.getOutputStream());
                readVar(in);                       // longueur du handshake
                readVar(in);                       // id 0
                readVar(in);                       // protocole
                byte[] host = new byte[readVar(in)];
                in.readFully(host);
                seenHost[0] = new String(host, StandardCharsets.UTF_8);
                in.readUnsignedShort();
                if (readVar(in) != 1) {
                    return;
                }
                readVar(in);                       // longueur de la demande
                readVar(in);                       // id 0
                byte[] body = json.getBytes(StandardCharsets.UTF_8);
                java.io.ByteArrayOutputStream packet = new java.io.ByteArrayOutputStream();
                DataOutputStream p = new DataOutputStream(packet);
                writeVar(p, 0);
                writeVar(p, body.length);
                p.write(body);
                writeVar(out, packet.size());
                out.write(packet.toByteArray());
                out.flush();
            } catch (IOException ignored) {
                // test terminé
            }
        });
        t.setDaemon(true);
        t.start();
        return t;
    }

    private static int readVar(DataInputStream in) throws IOException {
        int r = 0;
        for (int i = 0; i < 35; i += 7) {
            int b = in.readUnsignedByte();
            r |= (b & 0x7F) << i;
            if ((b & 0x80) == 0) {
                return r;
            }
        }
        throw new IOException();
    }

    private static void writeVar(DataOutputStream out, int v) throws IOException {
        while ((v & ~0x7F) != 0) {
            out.writeByte((v & 0x7F) | 0x80);
            v >>>= 7;
        }
        out.writeByte(v);
    }

    @Test
    void queryAgainstFakeServer() throws Exception {
        try (ServerSocket server = new ServerSocket(0, 1, java.net.InetAddress.getLoopbackAddress())) {
            String[] host = new String[1];
            fake(server, "{\"version\":{\"name\":\"§cSkyHand supporte 1.19.4 à 26.4.1\",\"protocol\":1}}", host);
            VersionRange r = VersionsProbe.query("127.0.0.1:" + server.getLocalPort(), 2000);
            assertEquals(new VersionRange("1.19.4", "26.4.1"), r);
            assertEquals("127.0.0.1", host[0]);
        }
    }

    @Test
    void unreachableSourceThrows() throws Exception {
        int port;
        try (ServerSocket s = new ServerSocket(0)) {
            port = s.getLocalPort();
        }
        int p = port;
        assertThrows(IOException.class, () -> VersionsProbe.query("127.0.0.1:" + p, 500));
    }

    @Test
    void probeKeepsLastKnownThenFallback() throws Exception {
        java.util.List<String> logs = new java.util.concurrent.CopyOnWriteArrayList<>();
        try (ServerSocket server = new ServerSocket(0, 1, java.net.InetAddress.getLoopbackAddress())) {
            VersionsProbe.Options o = new VersionsProbe.Options("127.0.0.1:" + server.getLocalPort(), 1, 500, "1.20", "1.21.1");
            VersionsProbe probe = new VersionsProbe(o, logs::add, logs::add);
            assertEquals(new VersionRange("1.20", "1.21.1"), probe.range());
            fake(server, "{\"version\":{\"name\":\"§cSkyHand supporte 1.19.4 à 26.4.1\"}}", new String[1]);
            probe.start(o);
            long end = System.currentTimeMillis() + 5000;
            while (!probe.range().equals(new VersionRange("1.19.4", "26.4.1")) && System.currentTimeMillis() < end) {
                Thread.sleep(20);
            }
            probe.stop();
            assertEquals(new VersionRange("1.19.4", "26.4.1"), probe.range());
            assertEquals(1, logs.size());
        }
    }

    @Test
    void tokensResolveInConfig() throws IOException {
        Settings s = SettingsLoader.load(Yml.parse("config.yml", """
                header-footer:
                  enabled: true
                  designs:
                    default:
                      header:
                      - 'Sky &7- %versions-min-short% &7à %versions-max-short%'
                """), Map.of(), Map.of());
        PlaceholderDef min = s.registry.find("%versions-min-short%");
        assertNotNull(min);
        assertEquals(PlaceholderDef.Kind.VERSIONS_MIN_SHORT, min.kind);
        assertEquals(PlaceholderDef.Kind.VERSIONS_MAX_SHORT, s.registry.find("%versions-max-short%").kind);
        assertEquals("127.0.0.1:25565", s.versions.source());
        assertEquals(5, s.versions.intervalMinutes());
        assertEquals("1.19.4", s.versions.fallbackMin());
    }

    @Test
    void tokensOfRange() {
        VersionRange r = new VersionRange("1.19.4", "26.4.1");
        assertEquals("1.19.4", r.token("min"));
        assertEquals("26.4", r.token("max-short"));
        assertNull(r.token("autre"));
    }
}
