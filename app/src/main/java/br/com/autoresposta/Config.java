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
    public static final int SCHEDULE_AWAY = 2;    // fora do horário: mensagem de ausência

    public static class Rule {
        public String keywords; // separadas por vírgula
        public String reply;

        public Rule(String keywords, String reply) {
            this.keywords = keywords;
            this.reply = reply;
        }
    }

    public static class Department {
        public String name;
        public String reply;   // pode usar {nome} e {setor}
        public String aliases; // outras palavras que escolhem este setor, separadas por vírgula
        public String phone = "";     // WhatsApp do atendente (com DDD) -> vira link clicável
        public String attendant = ""; // nome do atendente (opcional)

        public Department(String name, String reply, String aliases) {
            this.name = name;
            this.reply = reply;
            this.aliases = aliases == null ? "" : aliases;
        }
    }

    /** Estado da conversa de cada contato no menu de atendimento. */
    public static class FlowState {
        public static final int NONE = 0;      // ainda não recebeu o menu
        public static final int MENU = 1;      // lista de setores enviada, aguardando número ou nome
        public static final int DONE = 2;      // já escolheu o setor
        public static final int CLOSED = 3;    // recebeu o agradecimento final
        public static final int MORE_HELP = 4; // perguntou "precisa de algo mais?"
        public static final int ASKED = 5;     // perguntou "como posso te ajudar?" (sem lista)
        public static final int CLARIFY = 6;   // não entendeu e perguntou o tipo de atendimento

        public int stage = NONE;
        public long at = 0;       // última mensagem recebida desse contato
        public int invalid = 0;   // respostas fora das opções seguidas
        public long courtesyAt = 0; // última resposta de cortesia (bom dia / obrigado)
        public long fallbackAt = 0; // última vez que mandou "vou te passar o telefone da área..."
        public long awayAt = 0;     // última mensagem de ausência (fora do horário comercial)

        public FlowState copy() {
            FlowState f = new FlowState();
            f.stage = stage;
            f.at = at;
            f.invalid = invalid;
            f.courtesyAt = courtesyAt;
            f.fallbackAt = fallbackAt;
            f.awayAt = awayAt;
            return f;
        }
    }

    public boolean enabled = false;

    // ---------- Menu de atendimento ----------
    public boolean menuEnabled = true;
    public String menuHeader = "{saudacao}, {nome}! Como posso te ajudar ou deseja falar com algum departamento?";
    public String listHeader = "Certo, {nome}! Com qual departamento você deseja falar?";

    // ---------- Cumprimentos e agradecimentos ----------
    public boolean courtesyEnabled = true;
    public String greetingReply = "{saudacao}, {nome}! 😊 Em que posso ajudar?";
    public String thanksReply = "Nós que agradecemos, {nome}! Precisando, é só chamar. 😊";
    public List<Department> departments = new ArrayList<>();
    public int menuRestartMinutes = 60; // 0 = nunca recomeça sozinho
    public String moreHelpReply = "Precisa de algo mais, {nome}?";

    // ---------- Quando o app não tem a resposta ----------
    public boolean fallbackEnabled = true;
    public static final String OLD_FALLBACK = "Nesse caso, vou te passar o telefone da área administrativa "
            + "para que possa verificar se é possível.";
    public static final String OLD_FALLBACK_2 = "Certo, nesse caso, vou te passar o telefone da área "
            + "administrativa para que possa verificar se é possível atender a sua solicitação.";
    public String fallbackText = "Certo, nesse caso, vou te passar o telefone do suporte "
            + "(sistemas@segpartners.com.br) para que possa verificar se é possível atender a sua solicitação.";
    public String clarifyText = "Desculpa, {nome}, não consegui entender a sua solicitação. Pode informar para "
            + "qual tipo de atendimento está entrando em contato?";
    public String fallbackDept = "Sistemas"; // setor cujo atendente recebe esses casos
    public boolean contactAsNumber = false; // mostrar o número formatado em vez do link wa.me
    public static final String SISTEMAS_ALIASES = "sistema, suporte, acesso, senha, login";
    private boolean loadRulesAndSave = false;

    private static Department findDept(Config cfg, String name) {
        for (Department d : cfg.departments) {
            if (ReplyEngine.normalize(d.name).equals(ReplyEngine.normalize(name))) return d;
        }
        return null;
    }

    public static final String DEFAULT_DEPT_REPLY =
            "Certo, {nome}! Para falar com o setor de {setor}, toque no link abaixo e fale direto com o atendente:";

    public boolean defaultEnabled = true;
    public String defaultMessage = "Olá, {nome}! Recebi sua mensagem e responderei assim que possível.";
    public boolean pendingEnabled = true;
    public String pendingReply = "Vou verificar e já te dou um retorno, {nome}.";

    public List<Rule> rules = new ArrayList<>();

    public boolean scheduleEnabled = true;
    public int scheduleMode = SCHEDULE_AWAY;
    public String awayMessage = "{saudacao}, {nome}! Nosso horário de atendimento é de {horario}. "
            + "No momento estamos fora do horário comercial, mas vamos retornar sua mensagem {retorno}. 😊";
    public int startMinute = 9 * 60;   // 09:00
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
        cfg.pendingEnabled = sp.getBoolean("pendingEnabled", cfg.pendingEnabled);
        cfg.pendingReply = sp.getString("pendingReply", cfg.pendingReply);
        cfg.scheduleEnabled = sp.getBoolean("scheduleEnabled", cfg.scheduleEnabled);
        cfg.scheduleMode = sp.getInt("scheduleMode", cfg.scheduleMode);
        cfg.awayMessage = sp.getString("awayMessage", cfg.awayMessage);
        cfg.contactAsNumber = sp.getBoolean("contactAsNumber", cfg.contactAsNumber);
        cfg.startMinute = sp.getInt("startMinute", cfg.startMinute);
        cfg.endMinute = sp.getInt("endMinute", cfg.endMinute);
        cfg.daysMask = sp.getInt("daysMask", cfg.daysMask);
        cfg.ignoreGroups = sp.getBoolean("ignoreGroups", cfg.ignoreGroups);
        cfg.contactMode = sp.getInt("contactMode", cfg.contactMode);
        cfg.contactList = sp.getString("contactList", cfg.contactList);
        cfg.cooldownMinutes = sp.getInt("cooldownMinutes", cfg.cooldownMinutes);

        cfg.courtesyEnabled = sp.getBoolean("courtesyEnabled", cfg.courtesyEnabled);
        cfg.greetingReply = sp.getString("greetingReply", cfg.greetingReply);
        cfg.thanksReply = sp.getString("thanksReply", cfg.thanksReply);
        cfg.menuEnabled = sp.getBoolean("menuEnabled", cfg.menuEnabled);
        cfg.menuHeader = sp.getString("menuHeader", cfg.menuHeader)
                .replace(" Escolha o departamento:", "").replace("Escolha o departamento:", "").trim();
        cfg.listHeader = sp.getString("listHeader", cfg.listHeader);
        cfg.fallbackEnabled = sp.getBoolean("fallbackEnabled", cfg.fallbackEnabled);
        String fb = sp.getString("fallbackText", cfg.fallbackText);
        // atualiza os textos padrão antigos
        cfg.fallbackText = (fb.equals(OLD_FALLBACK) || fb.equals(OLD_FALLBACK_2)) ? cfg.fallbackText : fb;
        cfg.clarifyText = sp.getString("clarifyText", cfg.clarifyText);
        cfg.fallbackDept = sp.getString("fallbackDept", cfg.fallbackDept);
        if (sp.contains("menuRestartMinutes")) {
            cfg.menuRestartMinutes = sp.getInt("menuRestartMinutes", cfg.menuRestartMinutes);
        } else if (sp.contains("menuRestartHours")) {
            cfg.menuRestartMinutes = sp.getInt("menuRestartHours", 1) * 60; // versão antiga, em horas
        }
        cfg.moreHelpReply = sp.getString("moreHelpReply", cfg.moreHelpReply)
                .replace(" Escolha uma opção:", "").replace("Escolha uma opção:", "").trim();
        String deps = sp.getString("departments", null);
        if (deps == null) {
            String[][] defs = {
                    {"Emissão", "emitir, apólice, proposta, endosso"},
                    {"Conciliação", "comissão, comissões, extrato"},
                    {"Cobrança", "boleto, parcela, pagamento, pagar"},
                    {"Sinistros", "acidente, batida, roubo, furto, guincho, assistência"},
                    {"Administrativo", "adm, administração"},
                    {"Sistemas", SISTEMAS_ALIASES}};
            for (String[] d : defs) {
                cfg.departments.add(new Department(d[0], DEFAULT_DEPT_REPLY, d[1]));
            }
        } else {
            try {
                JSONArray arr = new JSONArray(deps);
                for (int i = 0; i < arr.length(); i++) {
                    JSONObject o = arr.getJSONObject(i);
                    String r = o.optString("r");
                    if (r.contains("9XXXX-XXXX")) r = DEFAULT_DEPT_REPLY; // texto de exemplo da versão antiga
                    Department d = new Department(o.optString("n"), r, o.optString("a"));
                    d.phone = o.optString("p");
                    d.attendant = o.optString("t");
                    cfg.departments.add(d);
                }
            } catch (Exception ignored) {
            }
        }

        // Uma vez só: casos sem resposta passam do Administrativo para o suporte de Sistemas
        if (!sp.getBoolean("migr_sistemas_v1", false)) {
            if (deps != null && findDept(cfg, "Sistemas") == null) {
                cfg.departments.add(new Department("Sistemas", DEFAULT_DEPT_REPLY, SISTEMAS_ALIASES));
            }
            if ("administrativo".equals(ReplyEngine.normalize(cfg.fallbackDept))) cfg.fallbackDept = "Sistemas";
            sp.edit().putBoolean("migr_sistemas_v1", true).apply();
            if (deps != null) {
                cfg.loadRulesAndSave = true;
            }
        }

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
        if (cfg.loadRulesAndSave) {
            cfg.loadRulesAndSave = false;
            cfg.save(c); // grava o departamento Sistemas adicionado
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
        JSONArray deps = new JSONArray();
        try {
            for (Department d : departments) {
                JSONObject o = new JSONObject();
                o.put("n", d.name);
                o.put("r", d.reply);
                o.put("a", d.aliases);
                o.put("p", d.phone);
                o.put("t", d.attendant);
                deps.put(o);
            }
        } catch (Exception ignored) {
        }
        c.getSharedPreferences(FILE, Context.MODE_PRIVATE).edit()
                .putBoolean("courtesyEnabled", courtesyEnabled)
                .putString("greetingReply", greetingReply)
                .putString("thanksReply", thanksReply)
                .putBoolean("menuEnabled", menuEnabled)
                .putString("menuHeader", menuHeader)
                .putString("listHeader", listHeader)
                .putBoolean("fallbackEnabled", fallbackEnabled)
                .putString("fallbackText", fallbackText)
                .putString("clarifyText", clarifyText)
                .putString("fallbackDept", fallbackDept)
                .putInt("menuRestartMinutes", menuRestartMinutes)
                .putString("moreHelpReply", moreHelpReply)
                .putString("departments", deps.toString())
                .putBoolean("enabled", enabled)
                .putBoolean("defaultEnabled", defaultEnabled)
                .putString("defaultMessage", defaultMessage)
                .putBoolean("pendingEnabled", pendingEnabled)
                .putString("pendingReply", pendingReply)
                .putBoolean("scheduleEnabled", scheduleEnabled)
                .putInt("scheduleMode", scheduleMode)
                .putString("awayMessage", awayMessage)
                .putBoolean("contactAsNumber", contactAsNumber)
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

    // ---------- Estado de cada conversa no menu ----------

    public static FlowState getFlow(Context c, String key) {
        FlowState f = new FlowState();
        String v = c.getSharedPreferences("flow", Context.MODE_PRIVATE)
                .getString(ReplyEngine.normalize(key), null);
        if (v == null) return f;
        try {
            String[] p = v.split("\\|");
            f.stage = Integer.parseInt(p[0]);
            f.at = Long.parseLong(p[1]);
            f.invalid = Integer.parseInt(p[2]);
            if (p.length > 3) f.courtesyAt = Long.parseLong(p[3]);
            if (p.length > 4) f.fallbackAt = Long.parseLong(p[4]);
            if (p.length > 5) f.awayAt = Long.parseLong(p[5]);
        } catch (Exception ignored) {
        }
        return f;
    }

    public static void setFlow(Context c, String key, FlowState f) {
        c.getSharedPreferences("flow", Context.MODE_PRIVATE).edit()
                .putString(ReplyEngine.normalize(key), f.stage + "|" + f.at + "|" + f.invalid + "|" + f.courtesyAt + "|" + f.fallbackAt + "|" + f.awayAt)
                .apply();
    }

    public static void clearFlow(Context c, String key) {
        c.getSharedPreferences("flow", Context.MODE_PRIVATE).edit()
                .remove(ReplyEngine.normalize(key)).apply();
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
