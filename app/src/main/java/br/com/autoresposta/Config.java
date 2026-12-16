package br.com.autoresposta;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONObject;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/** Todas as configurações do app, salvas no próprio celular. */
public class Config {

    public static final int CONTACTS_ALL = 0;
    public static final int CONTACTS_ONLY_LIST = 1;
    public static final int CONTACTS_EXCEPT_LIST = 2;

    public static final int SCHEDULE_OUTSIDE = 0; // responde só FORA do horário de funcionamento
    public static final int SCHEDULE_INSIDE = 1;  // responde só DENTRO do horário de funcionamento

    public static class Rule {
        public String keywords; // separadas por vírgula
        public String reply;

        public Rule(String keywords, String reply) {
            this.keywords = keywords;
            this.reply = reply;
        }
    }

    public boolean enabled = false;

    public boolean defaultEnabled = true;
    public String defaultMessage = "Olá, {nome}! Recebi sua mensagem e responderei assim que possível.";

    public List<Rule> rules = new ArrayList<>();

    public boolean scheduleEnabled = false;
    public int scheduleMode = SCHEDULE_OUTSIDE;
    public int startMinute = 8 * 60;   // 08:00
    public int endMinute = 18 * 60;    // 18:00
    public int daysMask = 0b0111110;   // segunda a sexta (bit 0 = domingo ... bit 6 = sábado)

    public boolean ignoreGroups = true;
    public int contactMode = CONTACTS_ALL;
    public String contactList = "";
    public int cooldownMinutes = 60;   // não repetir a mensagem padrão para o mesmo contato

    private static final String FILE = "config";

    public static Config load(Context c) {
        SharedPreferences sp = c.getSharedPreferences(FILE, Context.MODE_PRIVATE);
        Config cfg = new Config();
        cfg.enabled = sp.getBoolean("enabled", cfg.enabled);
        cfg.defaultEnabled = sp.getBoolean("defaultEnabled", cfg.defaultEnabled);
        cfg.defaultMessage = sp.getString("defaultMessage", cfg.defaultMessage);
        cfg.scheduleEnabled = sp.getBoolean("scheduleEnabled", cfg.scheduleEnabled);
        cfg.scheduleMode = sp.getInt("scheduleMode", cfg.scheduleMode);
        cfg.startMinute = sp.getInt("startMinute", cfg.startMinute);
        cfg.endMinute = sp.getInt("endMinute", cfg.endMinute);
        cfg.daysMask = sp.getInt("daysMask", cfg.daysMask);
        cfg.ignoreGroups = sp.getBoolean("ignoreGroups", cfg.ignoreGroups);
        cfg.contactMode = sp.getInt("contactMode", cfg.contactMode);
        cfg.contactList = sp.getString("contactList", cfg.contactList);
        cfg.cooldownMinutes = sp.getInt("cooldownMinutes", cfg.cooldownMinutes);

        String json = sp.getString("rules", null);
        if (json == null) {
            cfg.rules.add(new Rule("preço, valor, quanto custa",
                    "Olá, {nome}! Nossa tabela de preços: ..."));
            cfg.rules.add(new Rule("endereço, localização, onde fica",
                    "Estamos na Rua Exemplo, 123 - Centro."));
        } else {
            try {
                JSONArray arr = new JSONArray(json);
                for (int i = 0; i < arr.length(); i++) {
                    JSONObject o = arr.getJSONObject(i);
                    cfg.rules.add(new Rule(o.optString("k"), o.optString("r")));
                }
            } catch (Exception ignored) {
            }
        }
        return cfg;
    }

    public void save(Context c) {
        JSONArray arr = new JSONArray();
        try {
            for (Rule r : rules) {
                JSONObject o = new JSONObject();
                o.put("k", r.keywords);
                o.put("r", r.reply);
                arr.put(o);
            }
        } catch (Exception ignored) {
        }
        c.getSharedPreferences(FILE, Context.MODE_PRIVATE).edit()
                .putBoolean("enabled", enabled)
                .putBoolean("defaultEnabled", defaultEnabled)
                .putString("defaultMessage", defaultMessage)
                .putBoolean("scheduleEnabled", scheduleEnabled)
                .putInt("scheduleMode", scheduleMode)
                .putInt("startMinute", startMinute)
                .putInt("endMinute", endMinute)
                .putInt("daysMask", daysMask)
                .putBoolean("ignoreGroups", ignoreGroups)
                .putInt("contactMode", contactMode)
                .putString("contactList", contactList)
                .putInt("cooldownMinutes", cooldownMinutes)
                .putString("rules", arr.toString())
                .apply();
    }

    // ---------- Último envio por contato (para não repetir a mensagem padrão) ----------

    public static long getLastReply(Context c, String sender) {
        return c.getSharedPreferences("cooldown", Context.MODE_PRIVATE)
                .getLong(ReplyEngine.normalize(sender), 0L);
    }

    public static void setLastReply(Context c, String sender, long when) {
        c.getSharedPreferences("cooldown", Context.MODE_PRIVATE).edit()
                .putLong(ReplyEngine.normalize(sender), when).apply();
    }

    // ---------- Histórico ----------

    private static final int LOG_MAX = 50;

    public static synchronized void addLog(Context c, String line) {
        SharedPreferences sp = c.getSharedPreferences("log", Context.MODE_PRIVATE);
        JSONArray old;
        try {
            old = new JSONArray(sp.getString("items", "[]"));
        } catch (Exception e) {
            old = new JSONArray();
        }
        String stamp = new SimpleDateFormat("dd/MM HH:mm", Locale.getDefault()).format(new Date());
        JSONArray arr = new JSONArray();
        arr.put(stamp + " — " + line);
        for (int i = 0; i < old.length() && arr.length() < LOG_MAX; i++) {
            arr.put(old.optString(i));
        }
        sp.edit().putString("items", arr.toString()).apply();
    }

    public static String getLog(Context c) {
        try {
            JSONArray arr = new JSONArray(c.getSharedPreferences("log", Context.MODE_PRIVATE)
                    .getString("items", "[]"));
            if (arr.length() == 0) return "Nenhuma resposta enviada ainda.";
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < arr.length(); i++) {
                if (i > 0) sb.append("\n\n");
                sb.append(arr.optString(i));
            }
            return sb.toString();
        } catch (Exception e) {
            return "Nenhuma resposta enviada ainda.";
        }
    }

    public static void clearLog(Context c) {
        c.getSharedPreferences("log", Context.MODE_PRIVATE).edit().clear().apply();
    }
}
