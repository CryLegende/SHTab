package org.Cry_Legende.sHTab;

import org.Cry_Legende.sHTab.text.Colors;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.file.YamlConfiguration;

/** Textes de {@code messages.yml} (ceux du jar pour les clés absentes du fichier du serveur). */
public final class Messages {

    private final YamlConfiguration file;

    public Messages(YamlConfiguration file) {
        this.file = file;
    }

    /** Texte de la clé avec ses {@code %clé%} remplacés (paires clé, valeur) ; vide : rien à envoyer. */
    public String text(String key, String... pairs) {
        String s = file.getString(key);
        if (s == null) {
            return "";
        }
        for (int i = 0; i + 1 < pairs.length; i += 2) {
            s = s.replace("%" + pairs[i] + "%", pairs[i + 1]);
        }
        return s;
    }

    public void send(CommandSender to, String key, String... pairs) {
        String s = text(key, pairs);
        if (!s.isEmpty()) {
            to.sendMessage(Colors.parse(s, true));
        }
    }
}
