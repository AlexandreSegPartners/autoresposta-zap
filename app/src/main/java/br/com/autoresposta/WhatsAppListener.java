package br.com.autoresposta;

import android.app.Notification;
import android.app.PendingIntent;
import android.app.RemoteInput;
import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.Parcelable;
import android.service.notification.NotificationListenerService;
import android.service.notification.StatusBarNotification;

import java.util.Calendar;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Lê as notificações do WhatsApp e responde usando o botão "Responder" da própria notificação.
 */
public class WhatsAppListener extends NotificationListenerService {

    private static final String WHATSAPP = "com.whatsapp";
    private static final String WHATSAPP_BUSINESS = "com.whatsapp.w4b";
    private static final long REPLY_DELAY_MS = 1500;

    private final Handler handler = new Handler(Looper.getMainLooper());
    /** Última mensagem já tratada por contato, para não responder duas vezes à mesma notificação. */
    private final Map<String, String> lastHandled = new HashMap<>();
    private final Map<String, Long> lastHandledAt = new HashMap<>();
    /** Mesmo texto do mesmo contato dentro deste tempo = notificação repetida, não mensagem nova. */
    private static final long DUPLICATE_WINDOW_MS = 3 * 60_000L;

    @Override
    public void onNotificationPosted(StatusBarNotification sbn) {
        try {
            handle(sbn);
        } catch (Exception e) {
            // Nunca deixar o serviço cair por causa de uma notificação diferente do esperado
        }
    }

    private void handle(StatusBarNotification sbn) {
        String pkg = sbn.getPackageName();
        if (!WHATSAPP.equals(pkg) && !WHATSAPP_BUSINESS.equals(pkg)) return;

        Config cfg = Config.load(this);
        if (!cfg.enabled) return;

        Notification n = sbn.getNotification();
        if (n == null || (n.flags & Notification.FLAG_GROUP_SUMMARY) != 0) return;

        Notification.Action action = findReplyAction(n);
        if (action == null) return; // não é uma mensagem de conversa (ex.: chamada, backup)

        Bundle ex = n.extras;
        String title = str(ex.getCharSequence(Notification.EXTRA_TITLE));
        String selfName = str(ex.getCharSequence("android.selfDisplayName"));
        String text = str(ex.getCharSequence(Notification.EXTRA_TEXT));
        CharSequence convTitle = ex.getCharSequence("android.conversationTitle");
        boolean isGroup = ex.getBoolean("android.isGroupConversation", false)
                || (convTitle != null && convTitle.length() > 0)
                || title.contains(" @ ");

        // Formato moderno (MessagingStyle): pega a última mensagem e quem enviou
        boolean fromCustomer = false; // o WhatsApp informou quem mandou e não foi você
        Parcelable[] msgs = ex.getParcelableArray(Notification.EXTRA_MESSAGES);
        if (msgs != null && msgs.length > 0 && msgs[msgs.length - 1] instanceof Bundle) {
            Bundle last = (Bundle) msgs[msgs.length - 1];
            CharSequence t = last.getCharSequence("text");
            if (t != null) text = t.toString();
            CharSequence sender = last.getCharSequence("sender");
            if (sender == null && !isGroup) {
                // Mensagem enviada por você mesmo (ex.: nossa própria resposta automática)
                if (last.getParcelable("sender_person") == null) return;
            }
            if (sender != null && isSelf(sender.toString(), selfName)) return;
            if (sender != null) fromCustomer = true;
        }

        String contact = isGroup && convTitle != null ? convTitle.toString() : cleanTitle(title);
        if (contact.isEmpty() || text.isEmpty()) return;
        if (looksLikeSummary(text)) return;
        if (isSelf(contact, selfName)) return;
        if (wasSentRecently(text)) return;
        // Comparação com os nossos textos só quando o WhatsApp não disse quem mandou
        if (!fromCustomer && isOneOfOurReplies(cfg, text)) return;

        // Evita responder de novo quando o WhatsApp atualiza a mesma notificação
        String key = ReplyEngine.normalize(contact);
        String handled = lastHandled.get(key);
        Long handledAt = lastHandledAt.get(key);
        long nowMs = System.currentTimeMillis();
        if (text.equals(handled) && handledAt != null && nowMs - handledAt < DUPLICATE_WINDOW_MS) return;
        lastHandled.put(key, text);
        lastHandledAt.put(key, nowMs);

        Calendar now = Calendar.getInstance();
        long lastReplyAt = Config.getLastReply(this, contact);
        Config.FlowState flow = Config.getFlow(this, contact);
        ReplyEngine.Decision d = ReplyEngine.decide(cfg, contact, text, isGroup, now, lastReplyAt, flow);
        if (d.newState != null) Config.setFlow(this, contact, d.newState);
        if (d.reply == null) {
            // Registra no histórico por que não respondeu (ajuda a entender se "parou")
            Config.addLog(this, "⏸️ " + contact + ": “" + shorten(text) + "” → não respondeu: " + d.reason);
            return;
        }

        final String reply = d.reply;
        final String who = contact;
        final String received = text;
        final String reason = d.reason;
        final boolean isDefault = d.isDefault;
        handler.postDelayed(() -> {
            rememberSent(reply);
            if (send(action, reply)) {
                if (isDefault) Config.setLastReply(this, who, System.currentTimeMillis());
                Config.addLog(this, "✅ " + who + ": “" + shorten(received) + "” → " + reason);
            } else {
                Config.addLog(this, "❌ " + who + ": falha ao enviar (abra o WhatsApp e tente de novo)");
            }
        }, REPLY_DELAY_MS);
    }

    private static Notification.Action findReplyAction(Notification n) {
        if (n.actions != null) {
            for (Notification.Action a : n.actions) {
                if (hasRemoteInput(a)) return a;
            }
        }
        List<Notification.Action> wear = new Notification.WearableExtender(n).getActions();
        for (Notification.Action a : wear) {
            if (hasRemoteInput(a)) return a;
        }
        return null;
    }

    private static boolean hasRemoteInput(Notification.Action a) {
        RemoteInput[] ri = a.getRemoteInputs();
        return ri != null && ri.length > 0 && a.actionIntent != null;
    }

    private boolean send(Notification.Action action, String reply) {
        try {
            RemoteInput[] inputs = action.getRemoteInputs();
            Bundle results = new Bundle();
            for (RemoteInput ri : inputs) {
                results.putCharSequence(ri.getResultKey(), reply);
            }
            Intent intent = new Intent();
            intent.addFlags(Intent.FLAG_RECEIVER_FOREGROUND);
            RemoteInput.addResultsToIntent(inputs, intent, results);
            action.actionIntent.send(this, 0, intent);
            return true;
        } catch (PendingIntent.CanceledException | RuntimeException e) {
            return false;
        }
    }

    private static String cleanTitle(String title) {
        // Remove sufixos como "(3 mensagens)" ou "(2 messages)"
        return title.replaceAll("\\s*\\(\\d+\\s+\\p{L}+\\)\\s*$", "").trim();
    }

    private static boolean looksLikeSummary(String text) {
        String t = ReplyEngine.normalize(text);
        return t.matches("^\\d+ (novas mensagens|mensagens novas|new messages).*")
                || t.matches("^\\d+ mensagens de \\d+ conversas.*")
                || t.matches("^\\d+ messages from \\d+ chats.*");
    }

    // ---------- Travas contra responder às próprias respostas ----------

    private static final long RECENT_MS = 10 * 60_000L;
    private final Map<String, Long> recentSent = new HashMap<>();

    private synchronized void rememberSent(String reply) {
        long now = System.currentTimeMillis();
        recentSent.entrySet().removeIf(e -> now - e.getValue() > RECENT_MS);
        recentSent.put(ReplyEngine.normalize(reply), now);
    }

    private synchronized boolean wasSentRecently(String text) {
        Long when = recentSent.get(ReplyEngine.normalize(text));
        return when != null && System.currentTimeMillis() - when < RECENT_MS;
    }

    private static boolean isSelf(String name, String selfName) {
        String n = ReplyEngine.normalize(name);
        if (n.isEmpty()) return false;
        if (n.equals("voce") || n.equals("you") || n.equals("tu") || n.equals("usted")) return true;
        return !selfName.isEmpty() && n.equals(ReplyEngine.normalize(selfName));
    }

    /** Reconhece qualquer resposta do app, seja qual for o nome colocado no lugar de {nome}. */
    private static boolean isOneOfOurReplies(Config cfg, String text) {
        ReplyEngine.contactAsNumber = cfg.contactAsNumber;
        String t = ReplyEngine.normalize(text);
        if (matchesTemplate(cfg.defaultMessage, t)) return true;
        if (matchesTemplate(cfg.greetingReply, t)) return true;
        if (matchesTemplate(cfg.pendingReply, t)) return true;
        if (matchesTemplate(cfg.awayMessage, t)) return true;
        if (matchesTemplate(cfg.clarifyText, t)) return true;
        if (matchesTemplate(cfg.thanksReply, t)) return true;
        if (!cfg.departments.isEmpty()) {
            if (matchesTemplate(cfg.menuHeader, t)) return true;
            if (matchesTemplate(ReplyEngine.listMessage(cfg, "{nome}", "{saudacao}"), t)) return true;
            if (matchesTemplate(ReplyEngine.invalidMessage(cfg, "{nome}", "{saudacao}"), t)) return true;
            if (matchesTemplate(cfg.moreHelpReply, t)) return true;
            if (matchesTemplate(ReplyEngine.fallbackMessage(cfg, "{nome}", "{saudacao}"), t)) return true;
            for (Config.Department d : cfg.departments) {
                if (matchesTemplate(ReplyEngine.departmentMessage(cfg, d, "{nome}"), t)) return true;
            }
        }
        for (Config.Rule r : cfg.rules) {
            if (matchesTemplate(r.reply, t)) return true;
        }
        return false;
    }

    static boolean matchesTemplate(String template, String text) {
        if (template == null || template.trim().isEmpty() || text == null) return false;
        // Compara sem espaços e pontuação, com {nome} valendo qualquer nome (ou nenhum)
        String[] parts = ReplyEngine.normalize(template).split("\\{(nome|saudacao|horario|retorno|link)\\}", -1);
        StringBuilder rx = new StringBuilder();
        int fixed = 0;
        for (int i = 0; i < parts.length; i++) {
            if (i > 0) rx.append(".*");
            String part = strip(parts[i]);
            fixed += part.length();
            rx.append(java.util.regex.Pattern.quote(part));
        }
        // Texto quase todo variável (ex.: "{saudacao}, {nome}!") combinaria com qualquer mensagem: não compara
        if (fixed < 12) return false;
        return strip(ReplyEngine.normalize(text)).matches(rx.toString());
    }

    private static String strip(String s) {
        return s.replaceAll("[\\s\\p{Punct}]", "");
    }

    private static String str(CharSequence cs) {
        return cs == null ? "" : cs.toString().trim();
    }

    private static String shorten(String s) {
        s = s.replace('\n', ' ');
        return s.length() > 60 ? s.substring(0, 57) + "..." : s;
    }
}
