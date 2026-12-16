package br.com.autoresposta;

import java.text.Normalizer;
import java.util.Calendar;
import java.util.Locale;
import java.util.regex.Pattern;

/** Decide SE e O QUE responder. Não depende do Android, por isso também é usado no "Testar". */
public final class ReplyEngine {

    private ReplyEngine() {
    }

    public static class Decision {
        public final String reply;   // null = não responder
        public final String reason;
        public final boolean isDefault;

        Decision(String reply, String reason, boolean isDefault) {
            this.reply = reply;
            this.reason = reason;
            this.isDefault = isDefault;
        }
    }

    private static Decision no(String reason) {
        return new Decision(null, reason, false);
    }

    /**
     * @param lastReplyAt momento (ms) da última mensagem padrão enviada a este contato, ou 0
     */
    public static Decision decide(Config c, String sender, String text, boolean isGroup,
                                  Calendar now, long lastReplyAt) {
        if (isGroup && c.ignoreGroups) return no("Mensagem de grupo (grupos estão sendo ignorados)");
        if (!contactAllowed(c, sender)) return no("Contato barrado pelo filtro de contatos");
        if (c.scheduleEnabled && !scheduleAllows(c, now)) {
            return no(c.scheduleMode == Config.SCHEDULE_OUTSIDE
                    ? "Dentro do horário de funcionamento (só responde fora dele)"
                    : "Fora do horário de funcionamento (só responde dentro dele)");
        }

        // 1) Palavras-chave sempre respondem
        for (Config.Rule r : c.rules) {
            if (matches(r.keywords, text)) {
                return new Decision(fill(r.reply, sender), "Palavra-chave: " + r.keywords.trim(), false);
            }
        }

        // 2) Mensagem padrão (com intervalo para não repetir)
        if (!c.defaultEnabled || c.defaultMessage == null || c.defaultMessage.trim().isEmpty()) {
            return no("Nenhuma palavra-chave encontrada e a mensagem padrão está desligada");
        }
        if (c.cooldownMinutes > 0 && lastReplyAt > 0) {
            long passed = now.getTimeInMillis() - lastReplyAt;
            if (passed < c.cooldownMinutes * 60_000L) {
                return no("Mensagem padrão já enviada a este contato há menos de "
                        + c.cooldownMinutes + " min");
            }
        }
        return new Decision(fill(c.defaultMessage, sender), "Mensagem padrão", true);
    }

    // ---------- Horário ----------

    public static boolean scheduleAllows(Config c, Calendar now) {
        boolean inside = isInsideBusinessHours(c, now);
        return c.scheduleMode == Config.SCHEDULE_OUTSIDE ? !inside : inside;
    }

    static boolean isInsideBusinessHours(Config c, Calendar now) {
        int minute = now.get(Calendar.HOUR_OF_DAY) * 60 + now.get(Calendar.MINUTE);
        int day = now.get(Calendar.DAY_OF_WEEK) - 1; // 0 = domingo
        if (c.startMinute == c.endMinute) return dayOn(c, day); // dia inteiro
        if (c.startMinute < c.endMinute) {
            return dayOn(c, day) && minute >= c.startMinute && minute < c.endMinute;
        }
        // Expediente que vira a noite (ex.: 22:00 às 06:00)
        if (minute >= c.startMinute) return dayOn(c, day);
        if (minute < c.endMinute) return dayOn(c, (day + 6) % 7); // começou no dia anterior
        return false;
    }

    private static boolean dayOn(Config c, int day) {
        return (c.daysMask & (1 << day)) != 0;
    }

    // ---------- Contatos ----------

    static boolean contactAllowed(Config c, String sender) {
        if (c.contactMode == Config.CONTACTS_ALL) return true;
        boolean inList = inList(c.contactList, sender);
        return c.contactMode == Config.CONTACTS_ONLY_LIST ? inList : !inList;
    }

    private static boolean inList(String list, String sender) {
        if (list == null || sender == null) return false;
        String s = normalize(sender);
        String sDigits = sender.replaceAll("\\D", "");
        for (String raw : list.split("[,;\\n]")) {
            String entry = normalize(raw);
            if (entry.isEmpty()) continue;
            String eDigits = raw.replaceAll("\\D", "");
            if (eDigits.length() >= 8 && sDigits.length() >= 8
                    && (sDigits.endsWith(eDigits) || eDigits.endsWith(sDigits))) return true;
            if (s.equals(entry) || s.startsWith(entry + " ")) return true;
        }
        return false;
    }

    // ---------- Palavras-chave ----------

    static boolean matches(String keywords, String text) {
        if (keywords == null || text == null) return false;
        String t = normalize(text);
        for (String raw : keywords.split(",")) {
            String kw = normalize(raw);
            if (kw.isEmpty()) continue;
            Pattern p = Pattern.compile("(^|[^\\p{L}\\p{N}])" + Pattern.quote(kw) + "($|[^\\p{L}\\p{N}])");
            if (p.matcher(t).find()) return true;
        }
        return false;
    }

    // ---------- Utilidades ----------

    public static String normalize(String s) {
        if (s == null) return "";
        String n = Normalizer.normalize(s.toLowerCase(Locale.ROOT), Normalizer.Form.NFD);
        return n.replaceAll("\\p{M}", "").replaceAll("\\s+", " ").trim();
    }

    static String fill(String reply, String sender) {
        String first = sender == null ? "" : sender.trim();
        if (first.startsWith("+") || first.matches("^[\\d ()-]+$")) {
            first = ""; // contato não salvo: não usa o número como nome
        } else {
            int sp = first.indexOf(' ');
            if (sp > 0) first = first.substring(0, sp);
        }
        String out = reply.replace("{nome}", first);
        // Arruma "Olá, !" quando não há nome
        return out.replace(", !", "!").replace(" ,", ",").replace("  ", " ");
    }
}
