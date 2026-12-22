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
        /** Novo estado da conversa no menu (null = não mudou). */
        public final Config.FlowState newState;

        Decision(String reply, String reason, boolean isDefault) {
            this(reply, reason, isDefault, null);
        }

        Decision(String reply, String reason, boolean isDefault, Config.FlowState newState) {
            this.reply = reply;
            this.reason = reason;
            this.isDefault = isDefault;
            this.newState = newState;
        }
    }

    private static Decision no(String reason) {
        return new Decision(null, reason, false);
    }

    public static final int MAX_INVALID = 2;
    public static final String INVALID_PREFIX = "Não entendi. Responda com o número ou o nome do setor:";

    /**
     * @param lastReplyAt momento (ms) da última mensagem padrão enviada a este contato, ou 0
     * @param flow        estado do contato no menu de atendimento
     */
    public static Decision decide(Config c, String sender, String text, boolean isGroup,
                                  Calendar now, long lastReplyAt, Config.FlowState flow) {
        if (isGroup && c.ignoreGroups) return no("Mensagem de grupo (grupos estão sendo ignorados)");
        if (!contactAllowed(c, sender)) return no("Contato barrado pelo filtro de contatos");
        contactAsNumber = c.contactAsNumber;
        if (c.scheduleEnabled && c.scheduleMode == Config.SCHEDULE_AWAY) {
            if (!isInsideBusinessHours(c, now)) return away(c, sender, text, now, flow);
        } else if (c.scheduleEnabled && !scheduleAllows(c, now)) {
            return no(c.scheduleMode == Config.SCHEDULE_OUTSIDE
                    ? "Dentro do horário de funcionamento (só responde fora dele)"
                    : "Fora do horário de funcionamento (só responde dentro dele)");
        }

        String saud = greetingOf(text);
        if (saud == null) saud = greetingByTime(now);

        if (c.menuEnabled && !c.departments.isEmpty()) {
            return decideMenu(c, sender, text, now.getTimeInMillis(), flow, saud);
        }

        // Agradecimento (com o menu desligado)
        if (c.courtesyEnabled && isThanks(text)) {
            Config.FlowState st = flow == null ? new Config.FlowState() : flow.copy();
            if (now.getTimeInMillis() - st.courtesyAt < COURTESY_GAP_MS) {
                return no("Agradecimento já respondido há pouco");
            }
            st.courtesyAt = now.getTimeInMillis();
            return new Decision(fill(c.thanksReply, sender, saud), "Agradecimento", false, st);
        }

        // 1) Palavras-chave sempre respondem
        for (Config.Rule r : c.rules) {
            if (matches(r.keywords, text)) {
                return new Decision(fill(r.reply, sender), "Palavra-chave: " + r.keywords.trim(), false);
            }
        }

        // 2) Mensagem padrão: primeiro contato (ou depois do intervalo sem repetir)
        boolean hasDefault = c.defaultEnabled && c.defaultMessage != null && !c.defaultMessage.trim().isEmpty();
        boolean defaultDue = c.cooldownMinutes <= 0 || lastReplyAt <= 0
                || now.getTimeInMillis() - lastReplyAt >= c.cooldownMinutes * 60_000L;
        if (hasDefault && defaultDue) {
            return new Decision(fill(c.defaultMessage, sender, saud), "Mensagem padrão", true);
        }

        // 3) Já recebeu a mensagem padrão e não há palavra-chave: "vou verificar e já te dou um retorno"
        if (isOnlyGreeting(text) || isClosingOnly(text)) {
            return no("Só cumprimento/confirmação depois da mensagem padrão");
        }
        if (c.pendingEnabled && c.pendingReply != null && !c.pendingReply.trim().isEmpty()) {
            Config.FlowState st = flow == null ? new Config.FlowState() : flow.copy();
            if (now.getTimeInMillis() - st.fallbackAt < COURTESY_GAP_MS) {
                return new Decision(null, "\"Vou verificar\" já enviado há menos de 10 min", false, st);
            }
            st.fallbackAt = now.getTimeInMillis();
            return new Decision(fill(c.pendingReply, sender, saud), "Sem palavra-chave: vou verificar", false, st);
        }
        if (!hasDefault) return no("Nenhuma palavra-chave encontrada e a mensagem padrão está desligada");
        return no("Mensagem padrão já enviada a este contato há menos de " + c.cooldownMinutes + " min");
    }

    // ---------- Menu de atendimento ----------

    private static Decision decideMenu(Config c, String sender, String text, long nowMs,
                                       Config.FlowState old, String saud) {
        Config.FlowState st = old == null ? new Config.FlowState() : old.copy();
        if (st.stage != Config.FlowState.NONE && c.menuRestartMinutes > 0
                && nowMs - st.at > c.menuRestartMinutes * 60_000L) {
            st.stage = Config.FlowState.NONE; // muito tempo sem conversa: recomeça
        }
        st.at = nowMs;

        boolean thanks = c.courtesyEnabled && isThanks(text);
        boolean greetingOnly = isOnlyGreeting(text);
        int dept = matchDepartmentByName(c, text);     // citou um setor específico?
        boolean wantsList = asksForDepartment(text);   // pediu um setor sem dizer qual?

        switch (st.stage) {
            case Config.FlowState.NONE: {
                if (thanks) return courtesy(c.thanksReply, "Agradecimento", sender, saud, nowMs, st);
                if (dept >= 0) return goToDepartment(c, dept, sender, st);
                st.stage = Config.FlowState.ASKED;
                st.invalid = 0;
                return new Decision(fill(c.menuHeader, sender, saud), "Abertura: como posso ajudar?", false, st);
            }

            case Config.FlowState.MENU: { // lista mostrada: aguardando número ou nome
                int idx = matchDepartment(c, text);
                if (idx >= 0) return goToDepartment(c, idx, sender, st);
                if (thanks) return courtesy(c.thanksReply, "Agradecimento", sender, saud, nowMs, st);
                if (greetingOnly) return new Decision(null, "Só um cumprimento: aguardando a escolha do setor", false, st);
                st.invalid++;
                if (st.invalid >= MAX_INVALID) {
                    // de novo sem setor: passa o contato da área administrativa
                    return fallback(c, sender, saud, nowMs, st, "Resposta sem setor (2ª vez)");
                }
                return new Decision(invalidMessage(c, sender, saud), "Resposta sem setor: pediu para explicar",
                        false, st);
            }

            case Config.FlowState.MORE_HELP:
            case Config.FlowState.CLOSED: {
                boolean wasMoreHelp = st.stage == Config.FlowState.MORE_HELP;
                if (dept >= 0) return goToDepartment(c, dept, sender, st);
                if (wantsList) return showList(c, sender, saud, st);
                if (thanks || (isClosingOnly(text) && !isReopening(text))) {
                    // Não era nada / só despedida: finaliza com a saudação final
                    return courtesy(c.thanksReply, "Agradecimento", sender, saud, nowMs, st);
                }
                if (!wasMoreHelp) {
                    st.stage = Config.FlowState.MORE_HELP;
                    return new Decision(fill(c.moreHelpReply, sender, saud), "Voltou a falar: precisa de algo mais?", false, st);
                }
                // Respondeu ao "precisa de algo mais?" com algo que não cita setor
                Decision k = keywordOrQuiet(c, sender, text, st, null);
                if (k.reply != null) return k;
                return clarify(c, sender, saud, nowMs, st);
            }

            case Config.FlowState.CLARIFY: { // já perguntou "para qual tipo de atendimento?"
                if (dept >= 0) return goToDepartment(c, dept, sender, st);
                if (wantsList) return showList(c, sender, saud, st);
                if (thanks) return courtesy(c.thanksReply, "Agradecimento", sender, saud, nowMs, st);
                Decision k = keywordOrQuiet(c, sender, text, st, null);
                if (k.reply != null) {
                    st.stage = Config.FlowState.DONE;
                    return k;
                }
                // Mesmo assim sem informação do setor: contato da área administrativa
                return fallback(c, sender, saud, nowMs, st, "Explicação sem setor");
            }

            default: { // ASKED (perguntou "como posso ajudar?") ou DONE (já falou com um setor)
                if (dept >= 0 && st.stage == Config.FlowState.ASKED) return goToDepartment(c, dept, sender, st);
                if (wantsList) return showList(c, sender, saud, st);
                Decision k = keywordOrQuiet(c, sender, text, st, null);
                if (k.reply != null) return k;
                if (thanks) return courtesy(c.thanksReply, "Agradecimento", sender, saud, nowMs, st);
                if (greetingOnly && st.stage == Config.FlowState.DONE && c.courtesyEnabled) {
                    return courtesy(c.greetingReply, "Cumprimento", sender, saud, nowMs, st);
                }
                if (greetingOnly) {
                    return new Decision(null, "Só um cumprimento", false, st);
                }
                if (st.stage == Config.FlowState.DONE && isClosingOnly(text) && !isConfused(text)) {
                    return new Decision(null, "Cliente já encaminhado: só confirmação/despedida", false, st);
                }
                // Resposta que o app não entende ("não entendi", "certo", pergunta solta...)
                return clarify(c, sender, saud, nowMs, st);
            }
        }
    }

    /** "Desculpa, {nome}, não consegui entender... para qual tipo de atendimento?" */
    private static Decision clarify(Config c, String sender, String saud, long nowMs, Config.FlowState st) {
        if (nowMs - st.fallbackAt < COURTESY_GAP_MS) {
            return new Decision(null, "Contato da área administrativa já enviado há pouco", false, st);
        }
        st.stage = Config.FlowState.CLARIFY;
        return new Decision(fill(c.clarifyText, sender, saud), "Não entendeu: pediu o tipo de atendimento",
                false, st);
    }

    /** "não entendi", "como assim?", "hein?" */
    public static boolean isConfused(String text) {
        String t = " " + normalize(text).replaceAll("[^\\p{L} ]", " ").replaceAll("\\s+", " ").trim() + " ";
        return t.contains(" nao entendi ") || t.contains(" como assim ") || t.contains(" nao sei ")
                || t.contains(" hein ") || t.contains(" nao compreendi ") || t.contains(" que ")
                && t.trim().split(" ").length <= 2;
    }

    /** "Nesse caso, vou te passar o telefone da área administrativa..." + link do atendente. */
    private static Decision fallback(Config c, String sender, String saud, long nowMs,
                                     Config.FlowState st, String why) {
        if (!c.fallbackEnabled) {
            return new Decision(null, why + ": aguardando o atendente", false, st);
        }
        if (nowMs - st.fallbackAt < COURTESY_GAP_MS) {
            return new Decision(null, why + ": contato da área já enviado há pouco", false, st);
        }
        st.fallbackAt = nowMs;
        st.stage = Config.FlowState.DONE;
        st.invalid = 0;
        return new Decision(fallbackMessage(c, sender, saud), why + ": enviado o contato de " + c.fallbackDept,
                false, st);
    }

    public static String fallbackMessage(Config c, String sender, String saud) {
        String msg = fill(c.fallbackText, sender, saud);
        Config.Department d = findDepartment(c, c.fallbackDept);
        if (d != null) {
            String contact = contactLine(d);
            if (!contact.isEmpty()) msg += "\n\n" + contact;
        }
        return msg;
    }

    public static Config.Department findDepartment(Config c, String name) {
        String n = normalize(name);
        for (Config.Department d : c.departments) {
            if (normalize(d.name).equals(n)) return d;
        }
        return null;
    }

    /** Se true, mostra o número formatado (+55 11 98765-4321) em vez do link wa.me. */
    public static boolean contactAsNumber = false;

    /** "👉 Fale com Ana: https://wa.me/5511987654321" (ou o número, se não der para montar o link). */
    public static String contactLine(Config.Department d) {
        String link = waLink(d.phone, d.name);
        String who = d.attendant == null || d.attendant.trim().isEmpty()
                ? "Fale com o atendente" : "Fale com " + d.attendant.trim();
        if (link != null) return "👉 " + who + ": " + (contactAsNumber ? formatPhone(d.phone) : link);
        if (d.phone != null && !d.phone.trim().isEmpty()) return "👉 " + who + ": " + d.phone.trim();
        return "";
    }

    /** Link que abre o WhatsApp do atendente, com uma mensagem inicial já escrita. */
    public static String waLink(String phone, String deptName) {
        if (phone == null) return null;
        String digits = phone.replaceAll("\\D", "");
        if (digits.startsWith("0")) digits = digits.replaceFirst("^0+", "");
        if (digits.length() == 10 || digits.length() == 11) digits = "55" + digits; // DDD + número
        if (digits.length() < 12 || digits.length() > 13) return null;
        return "https://wa.me/" + digits; // link curto
    }

    private static String phoneDigits(String phone) {
        String digits = phone == null ? "" : phone.replaceAll("\\D", "").replaceFirst("^0+", "");
        if (digits.length() == 10 || digits.length() == 11) digits = "55" + digits;
        return digits;
    }

    /** +55 11 98765-4321 */
    public static String formatPhone(String phone) {
        String d = phoneDigits(phone);
        if (d.length() < 12 || d.length() > 13) return phone == null ? "" : phone.trim();
        String ddd = d.substring(2, 4), num = d.substring(4);
        int cut = num.length() - 4;
        return "+55 " + ddd + " " + num.substring(0, cut) + "-" + num.substring(cut);
    }

    private static Decision goToDepartment(Config c, int idx, String sender, Config.FlowState st) {
        Config.Department d = c.departments.get(idx);
        st.stage = Config.FlowState.DONE;
        st.invalid = 0;
        return new Decision(departmentMessage(c, d, sender), "Setor: " + d.name, false, st);
    }

    private static Decision showList(Config c, String sender, String saud, Config.FlowState st) {
        st.stage = Config.FlowState.MENU;
        st.invalid = 0;
        return new Decision(listMessage(c, sender, saud), "Pediu um departamento: lista enviada", false, st);
    }

    private static Decision keywordOrQuiet(Config c, String sender, String text, Config.FlowState st, String reason) {
        for (Config.Rule r : c.rules) {
            if (matches(r.keywords, text)) {
                return new Decision(fill(r.reply, sender), "Palavra-chave: " + r.keywords.trim(), false, st);
            }
        }
        return new Decision(null, reason == null ? "Nenhuma palavra-chave" : reason, false, st);
    }

    /** Pediu para falar com um setor sem dizer qual ("sim", "quero falar com um setor", "atendente"). */
    public static boolean asksForDepartment(String text) {
        String t = " " + normalize(text).replaceAll("[^\\p{L}\\p{N} ]", " ").replaceAll("\\s+", " ").trim() + " ";
        String[] triggers = {" departament", " setor", " area ", " areas ", " atendente", " humano", " opcao",
                " opcoes", " menu ", " transfer", " encaminh", " responsavel", " falar com alguem",
                " falar com uma pessoa", " falar com o pessoal", " lista "};
        for (String tr : triggers) {
            if (t.contains(tr)) return true;
        }
        // Resposta curta de "sim" à pergunta "deseja falar com algum departamento?"
        String[] words = t.trim().split(" ");
        if (words.length == 0 || words.length > 4 || t.trim().isEmpty()) return false;
        boolean hasYes = false;
        for (String w : words) {
            if (YES_WORDS.contains(w)) hasYes = true;
            else if (!GREETING_FILLERS.contains(w) && !w.equals("por") && !w.equals("favor")) return false;
        }
        return hasYes;
    }

    private static final java.util.Set<String> YES_WORDS = new java.util.HashSet<>(java.util.Arrays.asList(
            "sim", "s", "ss", "quero", "desejo", "gostaria", "claro", "pode", "ser", "isso", "favor", "positivo"));

    /** Setor citado pelo nome ou palavra alternativa (números só valem depois que a lista foi mostrada). */
    public static int matchDepartmentByName(Config c, String text) {
        if (text == null || text.trim().matches("^\\d{1,2}(\\D.*)?$")) return -1;
        return matchDepartment(c, text);
    }

    // ---------- Cumprimentos e agradecimentos ----------

    public static final long COURTESY_GAP_MS = 10 * 60_000L;

    private static Decision courtesy(String template, String reason, String sender, String saud,
                                     long nowMs, Config.FlowState st) {
        boolean isThanksReply = "Agradecimento".equals(reason);
        boolean recent = nowMs - st.courtesyAt < COURTESY_GAP_MS;
        // Agradecimento só é bloqueado se o último também foi agradecimento (sem atendimento no meio)
        if (recent && (!isThanksReply || st.stage == Config.FlowState.CLOSED)) {
            return new Decision(null, reason + " já respondido há pouco", false, st);
        }
        st.courtesyAt = nowMs;
        if (isThanksReply) st.stage = Config.FlowState.CLOSED; // saudação final
        return new Decision(fill(template, sender, saud), reason, false, st);
    }

    /** "Bom dia" / "Boa tarde" / "Boa noite" se o cliente usou um desses, senão null. */
    public static String greetingOf(String text) {
        String t = " " + normalize(text).replaceAll("[^\\p{L} ]", " ").replaceAll("\\s+", " ") + " ";
        if (t.contains(" bom dia ")) return "Bom dia";
        if (t.contains(" boa tarde ")) return "Boa tarde";
        if (t.contains(" boa noite ")) return "Boa noite";
        return null;
    }

    public static String greetingByTime(Calendar now) {
        int h = now.get(Calendar.HOUR_OF_DAY);
        if (h >= 5 && h < 12) return "Bom dia";
        if (h >= 12 && h < 18) return "Boa tarde";
        return "Boa noite";
    }

    private static final java.util.Set<String> GREETING_FILLERS = new java.util.HashSet<>(java.util.Arrays.asList(
            "bom", "boa", "dia", "tarde", "noite", "ola", "oi", "oie", "opa", "eai", "e", "ai", "tudo", "bem",
            "td", "bom", "blz", "beleza", "como", "vai", "voce", "vc", "pessoal", "a", "todos", "amigo", "amiga",
            "querida", "querido", "prezado", "prezada", "prezados", "hello", "hi"));

    /** Mensagem que é só um cumprimento ("bom dia", "oi, boa tarde! tudo bem?"). */
    public static boolean isOnlyGreeting(String text) {
        String t = normalize(text).replaceAll("[^\\p{L} ]", " ").replaceAll("\\s+", " ").trim();
        if (t.isEmpty()) return false;
        for (String w : t.split(" ")) {
            if (!GREETING_FILLERS.contains(w)) return false;
        }
        return true;
    }

    private static final java.util.Set<String> CLOSING_WORDS = new java.util.HashSet<>(java.util.Arrays.asList(
            "tchau", "tchauzinho", "ate", "mais", "logo", "breve", "amanha", "ok", "okay", "certo", "nada", "nao",
            "n", "so", "isso", "era", "mesmo", "entendi", "ta", "to", "tah", "perfeito", "show", "otimo", "otima",
            "de", "fim", "semana", "abraco", "abracos", "abs", "joia", "combinado", "tranquilo", "sim", "ss",
            "pronto", "resolvido", "por", "enquanto", "agora", "tudo", "certinho", "valeu", "falou", "flw",
            "bjs", "beijos", "obrigado", "obrigada", "muito", "mto", "pela", "atencao", "ajuda", "nos", "falamos",
            "precisa", "preciso", "nenhum", "nenhuma", "uma", "um", "coisa", "outra"));

    /** Só uma despedida ("tchau", "não, só isso", "ok", "boa noite", 👍). */
    public static boolean isClosingOnly(String text) {
        String t = normalize(text).replaceAll("[^\\p{L} ]", " ").replaceAll("\\s+", " ").trim();
        if (t.isEmpty()) return text != null && !text.trim().isEmpty(); // só emoji / pontuação
        for (String w : t.split(" ")) {
            if (!CLOSING_WORDS.contains(w) && !GREETING_FILLERS.contains(w)) return false;
        }
        return true;
    }

    private static final java.util.Set<String> OPENERS = new java.util.HashSet<>(java.util.Arrays.asList(
            "oi", "oie", "ola", "opa", "eai", "alo", "hello", "hi"));

    /** "oi", "olá, tudo bem?": o cliente está puxando conversa de novo, não se despedindo. */
    public static boolean isReopening(String text) {
        String t = normalize(text).replaceAll("[^\\p{L} ]", " ").replaceAll("\\s+", " ").trim();
        if (t.isEmpty()) return false;
        boolean opener = false;
        for (String w : t.split(" ")) {
            if (OPENERS.contains(w)) opener = true;
            else if (CLOSING_WORDS.contains(w) && !GREETING_FILLERS.contains(w)) return false;
        }
        return opener;
    }

    /** Agradecimento curto ("obrigado", "muito obrigada!", "valeu", "obg"). */
    public static boolean isThanks(String text) {
        String t = normalize(text).replaceAll("[^\\p{L} ]", " ").replaceAll("\\s+", " ").trim();
        if (t.isEmpty()) return false;
        String[] words = t.split(" ");
        if (words.length > 8) return false;
        for (String w : words) {
            if (w.startsWith("obrigad") || w.startsWith("brigad") || w.startsWith("agradec")
                    || w.equals("obg") || w.equals("obgd") || w.equals("obgda") || w.equals("valeu")
                    || w.equals("vlw") || w.equals("grato") || w.equals("grata")
                    || w.equals("thanks") || w.equals("thank")) {
                return true;
            }
        }
        return false;
    }

    /**
     * Descobre o setor escolhido pelo cliente: aceita o número ("4", "4 - sinistros"),
     * o nome ou uma palavra alternativa, sem acento, no singular/plural, abreviado
     * ("adm") ou com pequenos erros de digitação ("sinsitro"). Retorna -1 se não der para saber.
     */
    public static int matchDepartment(Config c, String text) {
        if (text == null) return -1;
        String raw = text.trim();
        java.util.regex.Matcher num = Pattern.compile("^(\\d{1,2})(\\D.*)?$", Pattern.DOTALL).matcher(raw);
        if (num.matches()) {
            int n = Integer.parseInt(num.group(1));
            return (n >= 1 && n <= c.departments.size()) ? n - 1 : -1;
        }

        String t = normalize(text).replaceAll("[^\\p{L}\\p{N} ]", " ").replaceAll("\\s+", " ").trim();
        if (t.isEmpty()) return -1;
        String[] words = t.split(" ");

        int best = -1, bestScore = 0;
        boolean tie = false;
        for (int i = 0; i < c.departments.size(); i++) {
            Config.Department d = c.departments.get(i);
            int score = 0;
            for (String term : (d.name + "," + d.aliases).split(",")) {
                score = Math.max(score, termScore(normalize(term).replaceAll("[^\\p{L}\\p{N} ]", " ").trim(), t, words));
            }
            if (score > bestScore) {
                bestScore = score;
                best = i;
                tie = false;
            } else if (score > 0 && score == bestScore) {
                tie = true;
            }
        }
        return (best >= 0 && !tie) ? best : -1;
    }

    /** 4 = igual, 3 = contém a palavra, 2 = abreviação, 1 = parecido (erro de digitação), 0 = não. */
    private static int termScore(String term, String t, String[] words) {
        if (term.isEmpty()) return 0;
        if (singular(t).equals(singular(term))) return 4;
        if ((" " + t + " ").contains(" " + term + " ")) return 3;
        String[] tw = term.split(" ");
        if (tw.length == 1) {
            String ts = singular(term);
            for (String w : words) {
                if (singular(w).equals(ts)) return 3;
            }
            if (words.length <= 2) {
                for (String w : words) {
                    if (w.length() >= 3 && term.startsWith(w)) return 2;
                }
            }
            for (String w : words) {
                if (w.length() >= 4 && ts.length() >= 4) {
                    int max = ts.length() <= 6 ? 1 : 2;
                    if (levenshtein(singular(w), ts) <= max) return 1;
                }
            }
        }
        return 0;
    }

    private static String singular(String s) {
        if (s.endsWith("oes")) return s.substring(0, s.length() - 3) + "ao";
        if (s.length() > 3 && s.endsWith("s")) return s.substring(0, s.length() - 1);
        return s;
    }

    private static int levenshtein(String a, String b) {
        int[] prev = new int[b.length() + 1];
        int[] cur = new int[b.length() + 1];
        for (int j = 0; j <= b.length(); j++) prev[j] = j;
        for (int i = 1; i <= a.length(); i++) {
            cur[0] = i;
            for (int j = 1; j <= b.length(); j++) {
                int cost = a.charAt(i - 1) == b.charAt(j - 1) ? 0 : 1;
                cur[j] = Math.min(Math.min(cur[j - 1] + 1, prev[j] + 1), prev[j - 1] + cost);
            }
            int[] tmp = prev;
            prev = cur;
            cur = tmp;
        }
        return prev[b.length()];
    }

    public static String optionsList(Config c) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < c.departments.size(); i++) {
            if (i > 0) sb.append('\n');
            sb.append(i + 1).append(" - ").append(c.departments.get(i).name);
        }
        return sb.toString();
    }

    public static String listMessage(Config c, String sender, String saud) {
        return fill(c.listHeader, sender, saud) + "\n\n" + optionsList(c)
                + "\n\nResponda com o número ou o nome do setor.";
    }

    public static String invalidMessage(Config c, String sender, String saud) {
        return fill(c.clarifyText, sender, saud) + "\n\n" + optionsList(c)
                + "\n\nResponda com o número ou o nome do setor.";
    }

    /**
     * Resposta do setor + link para o WhatsApp do atendente. Se o setor ainda não tem número,
     * usa o link do setor configurado para os casos sem resposta (ex.: Administrativo).
     */
    public static String departmentMessage(Config c, Config.Department d, String sender) {
        Config.Department target = d;
        if (waLink(d.phone, d.name) == null && (d.phone == null || d.phone.trim().isEmpty())) {
            Config.Department alt = findDepartment(c, c.fallbackDept);
            if (alt != null && waLink(alt.phone, alt.name) != null) target = alt;
        }
        String att = target.attendant == null ? "" : target.attendant.trim();
        String msg = fill(d.reply.replace("{setor}", d.name).replace("{atendente}", att), sender);
        if (msg.contains("{link}")) {
            String link = waLink(target.phone, target.name);
            String shown = contactAsNumber && link != null ? formatPhone(target.phone) : link;
            return msg.replace("{link}", shown != null ? shown
                    : (target.phone == null ? "" : target.phone.trim()));
        }
        String contact = contactLine(target);
        return contact.isEmpty() ? msg : msg + "\n\n" + contact;
    }

    // ---------- Fora do horário comercial ----------

    private static Decision away(Config c, String sender, String text, Calendar now, Config.FlowState flow) {
        Config.FlowState st = flow == null ? new Config.FlowState() : flow.copy();
        long lastOpen = lastOpeningBefore(c, now);
        if (st.awayAt > 0 && st.awayAt >= lastOpen) {
            return new Decision(null, "Fora do horário: mensagem de ausência já enviada", false, st);
        }
        st.awayAt = now.getTimeInMillis();
        String saud = greetingOf(text);
        if (saud == null) saud = greetingByTime(now);
        return new Decision(awayMessage(c, sender, saud, now), "Fora do horário comercial", false, st);
    }

    public static String awayMessage(Config c, String sender, String saud, Calendar now) {
        String t = c.awayMessage
                .replace("{horario}", hoursText(c)).replace("{horário}", hoursText(c))
                .replace("{retorno}", nextOpeningText(c, now));
        return fill(t, sender, saud);
    }

    /** Início do expediente mais recente (antes de agora), em ms; 0 se não houver. */
    static long lastOpeningBefore(Config c, Calendar now) {
        for (int back = 0; back <= 7; back++) {
            Calendar d = (Calendar) now.clone();
            d.add(Calendar.DAY_OF_MONTH, -back);
            d.set(Calendar.HOUR_OF_DAY, c.startMinute / 60);
            d.set(Calendar.MINUTE, c.startMinute % 60);
            d.set(Calendar.SECOND, 0);
            d.set(Calendar.MILLISECOND, 0);
            if (dayOn(c, d.get(Calendar.DAY_OF_WEEK) - 1) && !d.after(now)) return d.getTimeInMillis();
        }
        return 0;
    }

    private static final String[] WEEKDAYS = {"no domingo", "na segunda-feira", "na terça-feira",
            "na quarta-feira", "na quinta-feira", "na sexta-feira", "no sábado"};

    /** "hoje a partir das 09:00", "amanhã a partir das 09:00", "na segunda-feira a partir das 09:00". */
    public static String nextOpeningText(Config c, Calendar now) {
        String hour = String.format(Locale.ROOT, "%02d:%02d", c.startMinute / 60, c.startMinute % 60);
        for (int fwd = 0; fwd <= 7; fwd++) {
            Calendar d = (Calendar) now.clone();
            d.add(Calendar.DAY_OF_MONTH, fwd);
            d.set(Calendar.HOUR_OF_DAY, c.startMinute / 60);
            d.set(Calendar.MINUTE, c.startMinute % 60);
            d.set(Calendar.SECOND, 0);
            if (!dayOn(c, d.get(Calendar.DAY_OF_WEEK) - 1) || !d.after(now)) continue;
            String when = fwd == 0 ? "hoje" : fwd == 1 ? "amanhã" : WEEKDAYS[d.get(Calendar.DAY_OF_WEEK) - 1];
            return when + " a partir das " + hour;
        }
        return "no próximo dia útil";
    }

    private static final String[] DAY_SHORT = {"dom", "seg", "ter", "qua", "qui", "sex", "sáb"};

    /** "segunda a sexta, das 09:00 às 18:00" */
    public static String hoursText(Config c) {
        String days;
        if (c.daysMask == 0b0111110) days = "segunda a sexta";
        else if (c.daysMask == 0b1111110) days = "segunda a sábado";
        else if (c.daysMask == 0b1111111) days = "todos os dias";
        else {
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < 7; i++) {
                if ((c.daysMask & (1 << i)) != 0) {
                    if (sb.length() > 0) sb.append(", ");
                    sb.append(DAY_SHORT[i]);
                }
            }
            days = sb.toString();
        }
        return days + ", das " + String.format(Locale.ROOT, "%02d:%02d", c.startMinute / 60, c.startMinute % 60)
                + " às " + String.format(Locale.ROOT, "%02d:%02d", c.endMinute / 60, c.endMinute % 60);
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
        return fill(reply, sender, greetingByTime(Calendar.getInstance()));
    }

    static String fill(String reply, String sender, String saud) {
        if (reply == null) return "";
        reply = reply.replace("{saudacao}", saud).replace("{saudação}", saud)
                .replace("{Saudacao}", saud).replace("{Saudação}", saud);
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
