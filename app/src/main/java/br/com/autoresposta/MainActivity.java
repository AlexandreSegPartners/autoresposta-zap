package br.com.autoresposta;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.TimePickerDialog;
import android.content.ComponentName;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.view.Menu;
import android.view.MenuItem;
import android.widget.ImageView;
import android.os.Bundle;
import android.provider.Settings;
import android.service.notification.NotificationListenerService;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import java.util.Calendar;
import java.util.Locale;

public class MainActivity extends Activity {

    // Paleta Grupo SegPartners
    // (os valores mudam no modo escuro; veja applyPalette)
    private int MARINHO = Color.parseColor("#2E3F6B");
    private int AZUL = Color.parseColor("#2F6CAB");
    private int AZUL_CLARO = Color.parseColor("#EAF1F9");
    private int TEXTO_APOIO = Color.parseColor("#5E6677");
    private int CARTAO = Color.WHITE;
    private int BORDA = Color.parseColor("#D9DEE8");
    private int ALERTA = Color.parseColor("#B3261E");

    private boolean dark;

    /** Seções da tela: só uma fica aberta por vez. */
    private final java.util.List<LinearLayout> sections = new java.util.ArrayList<>();
    private final java.util.List<TextView> arrows = new java.util.ArrayList<>();
    private ScrollView scroll;

    private void applyPalette() {
        if (!dark) return;
        MARINHO = Color.parseColor("#9DB8E6");
        AZUL = Color.parseColor("#3A78BC");
        AZUL_CLARO = Color.parseColor("#232E45");
        TEXTO_APOIO = Color.parseColor("#A9B1C1");
        CARTAO = Color.parseColor("#1B2130");
        BORDA = Color.parseColor("#2C3547");
        ALERTA = Color.parseColor("#F2B8B5");
    }
    private static final String[] DAY_NAMES = {"Dom", "Seg", "Ter", "Qua", "Qui", "Sex", "Sáb"};

    private Config cfg;

    private TextView statusText;
    private Button accessButton;
    private Switch enabledSwitch;

    private CheckBox menuCheck;
    private EditText menuHeader, listHeaderEdit, menuRestart, moreHelpEdit;
    private CheckBox fallbackCheck, contactNumberCheck;
    private RadioButton modeAway;
    private EditText awayEdit;
    private EditText fallbackTextEdit, fallbackDeptEdit, clarifyEdit;
    private LinearLayout deptBox;

    private CheckBox courtesyCheck;
    private EditText greetingEdit, thanksEdit;

    private CheckBox defaultCheck;
    private EditText defaultMsg, pendingEdit;
    private CheckBox pendingCheck;

    private LinearLayout rulesBox;

    private CheckBox scheduleCheck;
    private RadioButton modeOutside, modeInside;
    private Button startBtn, endBtn;
    private final CheckBox[] dayChecks = new CheckBox[7];

    private CheckBox ignoreGroupsCheck;
    private RadioButton contactsAll, contactsOnly, contactsExcept;
    private EditText contactList, cooldownEdit;

    private EditText testName, testMsg;
    private TextView testResult;

    private TextView logText;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        dark = getSharedPreferences("ui", MODE_PRIVATE).getBoolean("dark", false);
        setTheme(dark ? R.style.Tema_SegPartners_Escuro : R.style.Tema_SegPartners);
        applyPalette();
        super.onCreate(savedInstanceState);
        cfg = Config.load(this);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(16), dp(12), dp(16), dp(32));

        buildHeader(root);
        buildStatus(root);
        buildMenu(root);
        buildCourtesy(root);
        buildDefault(root);
        buildRules(root);
        buildSchedule(root);
        buildFilters(root);
        buildTest(root);
        buildLog(root);

        scroll = new ScrollView(this);
        scroll.addView(root);
        setContentView(scroll);
    }

    // ================= Modo claro / escuro (botão no topo) =================

    @Override
    public boolean onCreateOptionsMenu(Menu menu) {
        MenuItem it = menu.add(0, 1, 0, dark ? "☀️ Claro" : "🌙 Escuro");
        it.setShowAsAction(MenuItem.SHOW_AS_ACTION_ALWAYS | MenuItem.SHOW_AS_ACTION_WITH_TEXT);
        return true;
    }

    @Override
    public boolean onOptionsItemSelected(MenuItem item) {
        if (item.getItemId() == 1) {
            readForm();
            cfg.save(this);
            getSharedPreferences("ui", MODE_PRIVATE).edit().putBoolean("dark", !dark).apply();
            recreate();
            return true;
        }
        return super.onOptionsItemSelected(item);
    }

    private void buildHeader(LinearLayout root) {
        LinearLayout box = new LinearLayout(this);
        box.setGravity(Gravity.CENTER);
        box.setPadding(dp(16), dp(12), dp(16), dp(12));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(Color.WHITE); // o logo tem letras azul-marinho: fundo sempre claro
        bg.setCornerRadius(dp(12));
        if (dark) bg.setStroke(dp(1), BORDA);
        box.setBackground(bg);
        ImageView logo = new ImageView(this);
        logo.setImageResource(R.drawable.logo_segpartners);
        logo.setAdjustViewBounds(true);
        logo.setContentDescription("Grupo SegPartners");
        logo.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(52)));
        box.addView(logo);
        root.addView(box);
    }

    @Override
    protected void onResume() {
        super.onResume();
        refreshStatus();
        logText.setText(Config.getLog(this));
        if (hasNotificationAccess()) {
            try {
                NotificationListenerService.requestRebind(
                        new ComponentName(this, WhatsAppListener.class));
            } catch (Exception ignored) {
            }
        }
    }

    @Override
    protected void onPause() {
        super.onPause();
        readForm();
        cfg.save(this);
    }

    // ================= Seções =================

    private void buildStatus(LinearLayout root) {
        LinearLayout card = card(root, "Status");

        statusText = new TextView(this);
        statusText.setTextSize(15);
        card.addView(statusText);

        accessButton = button("Liberar acesso às notificações", v ->
                startActivity(new Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)));
        card.addView(accessButton);

        enabledSwitch = new Switch(this);
        enabledSwitch.setText("Respostas automáticas ligadas");
        enabledSwitch.setTextSize(17);
        enabledSwitch.setTypeface(Typeface.DEFAULT_BOLD);
        enabledSwitch.setPadding(0, dp(12), 0, dp(4));
        enabledSwitch.setChecked(cfg.enabled);
        enabledSwitch.setOnCheckedChangeListener((b, on) -> {
            if (on && !hasNotificationAccess()) {
                Toast.makeText(this, "Primeiro libere o acesso às notificações.", Toast.LENGTH_LONG).show();
            }
            readForm();
            cfg.save(this);
            refreshStatus();
        });
        card.addView(enabledSwitch);

        card.addView(button("Evitar que o Android feche o app (bateria)", v -> {
            try {
                startActivity(new Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS));
            } catch (Exception e) {
                Toast.makeText(this, "Abra Configurações > Bateria e deixe o app sem restrição.",
                        Toast.LENGTH_LONG).show();
            }
        }));
    }

    private void buildMenu(LinearLayout root) {
        LinearLayout card = card(root, "Menu de atendimento");
        card.addView(hint("Na primeira mensagem, o cliente recebe só a abertura (sem a lista). Se ele citar um "
                + "setor (\"boleto\", \"sinistro\"...), recebe direto o contato do setor. Se pedir um departamento "
                + "sem dizer qual (\"sim\", \"setor\", \"atendente\"), recebe a lista numerada. Se o app não "
                + "tiver a resposta, passa o contato do setor configurado abaixo. Aceita sem acento, plural, abreviação e pequenos erros de digitação. "
                + "Com o menu ligado, a mensagem padrão não é usada."));
        menuCheck = check("Usar menu de atendimento", cfg.menuEnabled);
        card.addView(menuCheck);

        card.addView(hint("Mensagem de abertura. Use {nome} e {saudacao} (vira Bom dia, Boa tarde ou Boa noite, "
                + "igual ao cliente ou conforme o horário):"));
        menuHeader = edit(cfg.menuHeader, true);
        card.addView(menuHeader);

        card.addView(hint("Texto antes da lista de departamentos (enviada só quando o cliente pede):"));
        listHeaderEdit = edit(cfg.listHeader, true);
        card.addView(listHeaderEdit);

        card.addView(hint("Departamentos (o número é a ordem da lista). Toque para editar. "
                + "Na resposta, use {nome} e {setor}."));
        deptBox = new LinearLayout(this);
        deptBox.setOrientation(LinearLayout.VERTICAL);
        card.addView(deptBox);
        card.addView(button("+ Adicionar departamento", v -> editDept(-1)));
        refreshDepts();

        card.addView(hint("Quando o app não entender a resposta (\"não entendi\", \"certo\", pergunta que não "
                + "cita setor), ele primeiro pergunta (use {nome}):"));
        clarifyEdit = edit(cfg.clarifyText, true);
        card.addView(clarifyEdit);
        card.addView(hint("Se mesmo assim a resposta não indicar um setor:"));
        fallbackCheck = check("Passar o contato de um setor", cfg.fallbackEnabled);
        card.addView(fallbackCheck);
        fallbackTextEdit = edit(cfg.fallbackText, true);
        card.addView(fallbackTextEdit);
        card.addView(hint("Setor cujo atendente recebe esses casos (nome igual ao da lista acima). "
                + "O link do WhatsApp dele vai logo abaixo da mensagem:"));
        fallbackDeptEdit = edit(cfg.fallbackDept, false);
        card.addView(fallbackDeptEdit);

        contactNumberCheck = check("Mostrar o número do atendente (+55 11 98765-4321) em vez do link wa.me",
                cfg.contactAsNumber);
        card.addView(contactNumberCheck);

        card.addView(hint("Pergunta enviada quando o cliente volta a falar depois da saudação final. "
                + "Use {nome} e {saudacao}:"));
        moreHelpEdit = edit(cfg.moreHelpReply, true);
        card.addView(moreHelpEdit);

        card.addView(hint("Recomeçar o atendimento (mandar o menu de abertura de novo) depois de quantos "
                + "MINUTOS sem conversa? 0 = nunca"));
        menuRestart = edit(String.valueOf(cfg.menuRestartMinutes), false);
        menuRestart.setInputType(InputType.TYPE_CLASS_NUMBER);
        card.addView(menuRestart);
    }

    private void refreshDepts() {
        deptBox.removeAllViews();
        if (cfg.departments.isEmpty()) {
            deptBox.addView(hint("Nenhum departamento cadastrado."));
        }
        for (int i = 0; i < cfg.departments.size(); i++) {
            final int idx = i;
            Config.Department d = cfg.departments.get(i);
            LinearLayout item = listItem();
            TextView k = new TextView(this);
            k.setText((i + 1) + " - " + d.name);
            k.setTypeface(Typeface.DEFAULT_BOLD);
            k.setTextSize(15);
            k.setTextColor(MARINHO);
            item.addView(k);
            if (d.aliases != null && !d.aliases.trim().isEmpty()) {
                TextView al = new TextView(this);
                al.setText("também: " + d.aliases);
                al.setTextSize(13);
                al.setTextColor(TEXTO_APOIO);
                item.addView(al);
            }
            TextView ph = new TextView(this);
            boolean hasLink = ReplyEngine.waLink(d.phone, d.name) != null;
            ph.setText(hasLink
                    ? "📱 " + d.phone + (d.attendant.isEmpty() ? "" : " (" + d.attendant + ")")
                    : "⚠️ Falta o WhatsApp do atendente (até lá, vai o link de " + cfg.fallbackDept + ")");
            ph.setTextSize(13);
            ph.setTextColor(hasLink ? TEXTO_APOIO : Color.parseColor("#B3261E"));
            item.addView(ph);
            TextView rep = new TextView(this);
            rep.setText("↳ " + d.reply);
            rep.setTextSize(14);
            item.addView(rep);
            item.setOnClickListener(v -> editDept(idx));
            deptBox.addView(item);
        }
    }

    private void editDept(int index) {
        boolean isNew = index < 0;
        Config.Department d = isNew ? new Config.Department("", "", "") : cfg.departments.get(index);

        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(20), dp(8), dp(20), 0);
        EditText name = edit(d.name, false);
        name.setHint("Nome do departamento (ex.: Sinistros)");
        EditText rep = edit(d.reply, true);
        rep.setHint("Resposta com o contato do setor (pode usar {nome} e {setor})");
        EditText alt = edit(d.aliases, false);
        alt.setHint("Outras palavras que escolhem o setor (opcional, separe por vírgula)");
        alt.setInputType(InputType.TYPE_CLASS_TEXT);
        EditText phone = edit(d.phone, false);
        phone.setHint("WhatsApp do atendente com DDD (ex.: 11 98765-4321)");
        phone.setInputType(InputType.TYPE_CLASS_PHONE);
        EditText att = edit(d.attendant, false);
        att.setHint("Nome do atendente (opcional)");
        box.addView(name);
        box.addView(alt);
        box.addView(phone);
        box.addView(att);
        box.addView(rep);
        TextView tip = hint("O link curto para o WhatsApp do atendente (wa.me/55...) é colocado no fim da resposta. "
                + "Se quiser em outro lugar do texto, use {link}. Também pode usar {nome}, {setor} e {atendente}.");
        box.addView(tip);

        AlertDialog.Builder b = new AlertDialog.Builder(this)
                .setTitle(isNew ? "Novo departamento" : "Editar departamento")
                .setView(box)
                .setPositiveButton("Salvar", (dlg, w) -> {
                    String n = name.getText().toString().trim();
                    String r = rep.getText().toString().trim();
                    if (n.isEmpty() || r.isEmpty()) {
                        Toast.makeText(this, "Preencha o nome e a resposta.", Toast.LENGTH_SHORT).show();
                        return;
                    }
                    String a = alt.getText().toString().trim();
                    String ph = phone.getText().toString().trim();
                    if (!ph.isEmpty() && ReplyEngine.waLink(ph, n) == null) {
                        Toast.makeText(this, "Confira o número: use DDD + número, ex.: 11 98765-4321",
                                Toast.LENGTH_LONG).show();
                    }
                    Config.Department target = d;
                    if (isNew) {
                        target = new Config.Department(n, r, a);
                        cfg.departments.add(target);
                    }
                    target.name = n;
                    target.reply = r;
                    target.aliases = a;
                    target.phone = ph;
                    target.attendant = att.getText().toString().trim();
                    readForm();
                    cfg.save(this);
                    refreshDepts();
                })
                .setNegativeButton("Cancelar", null);
        if (!isNew) {
            b.setNeutralButton("Excluir", (dlg, w) -> {
                cfg.departments.remove(index);
                readForm();
                cfg.save(this);
                refreshDepts();
            });
        }
        b.show();
    }

    private LinearLayout listItem() {
        LinearLayout item = new LinearLayout(this);
        item.setOrientation(LinearLayout.VERTICAL);
        item.setPadding(dp(10), dp(8), dp(10), dp(8));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(AZUL_CLARO);
        bg.setCornerRadius(dp(8));
        item.setBackground(bg);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = dp(8);
        item.setLayoutParams(lp);
        return item;
    }

    private void buildCourtesy(LinearLayout root) {
        LinearLayout card = card(root, "Cumprimentos e agradecimentos");
        card.addView(hint("Responde a \"bom dia\", \"boa tarde\", \"boa noite\" e a \"obrigado\", \"valeu\", "
                + "\"obg\" etc. A mesma cortesia não é repetida para o contato em menos de 10 minutos."));
        courtesyCheck = check("Responder cumprimentos e agradecimentos", cfg.courtesyEnabled);
        card.addView(courtesyCheck);
        card.addView(hint("Resposta ao cumprimento (depois que o cliente já escolheu o setor). "
                + "Use {nome} e {saudacao}:"));
        greetingEdit = edit(cfg.greetingReply, true);
        card.addView(greetingEdit);
        card.addView(hint("Saudação final: resposta ao agradecimento e ao encerramento (quando, depois do "
                + "\"precisa de algo mais?\", o cliente responde algo que não é um setor):"));
        thanksEdit = edit(cfg.thanksReply, true);
        card.addView(thanksEdit);
    }

    private void buildDefault(LinearLayout root) {
        LinearLayout card = card(root, "Mensagem padrão");
        card.addView(hint("Usada só com o menu de atendimento desligado. Enviada no primeiro contato do cliente "
                + "(e de novo depois do intervalo definido em Filtros), quando a mensagem não tiver palavra-chave. "
                + "Use {nome} e {saudacao} (Bom dia / Boa tarde / Boa noite)."));
        defaultCheck = check("Enviar mensagem padrão", cfg.defaultEnabled);
        card.addView(defaultCheck);
        defaultMsg = edit(cfg.defaultMessage, true);
        card.addView(defaultMsg);

        card.addView(hint("Depois da mensagem padrão, quando o cliente escrever algo sem palavra-chave "
                + "(no máximo uma vez a cada 10 minutos). Use {nome} e {saudacao}:"));
        pendingCheck = check("Responder \"vou verificar\"", cfg.pendingEnabled);
        card.addView(pendingCheck);
        pendingEdit = edit(cfg.pendingReply, true);
        card.addView(pendingEdit);
    }

    private void buildRules(LinearLayout root) {
        LinearLayout card = card(root, "Respostas por palavra-chave");
        card.addView(hint("Separe várias palavras por vírgula. Maiúsculas e acentos não importam. "
                + "Palavras-chave sempre respondem, mesmo que o contato já tenha recebido a mensagem padrão."));
        rulesBox = new LinearLayout(this);
        rulesBox.setOrientation(LinearLayout.VERTICAL);
        card.addView(rulesBox);
        card.addView(button("+ Adicionar palavra-chave", v -> editRule(-1)));
        refreshRules();
    }

    private void buildSchedule(LinearLayout root) {
        LinearLayout card = card(root, "Horário comercial");
        scheduleCheck = check("Usar horário comercial", cfg.scheduleEnabled);
        card.addView(scheduleCheck);

        RadioGroup mode = new RadioGroup(this);
        modeAway = radio("Fora do horário: enviar a mensagem de ausência");
        modeInside = radio("Fora do horário: não responder nada");
        modeOutside = radio("Responder só FORA do horário");
        mode.addView(modeAway);
        mode.addView(modeInside);
        mode.addView(modeOutside);
        (cfg.scheduleMode == Config.SCHEDULE_INSIDE ? modeInside
                : cfg.scheduleMode == Config.SCHEDULE_OUTSIDE ? modeOutside : modeAway).setChecked(true);
        card.addView(mode);

        card.addView(hint("Mensagem de ausência (enviada uma vez por cliente em cada período fora do horário). "
                + "Use {nome}, {saudacao}, {horario} (ex.: segunda a sexta, das 09:00 às 18:00) e {retorno} "
                + "(ex.: amanhã a partir das 09:00 / na segunda-feira a partir das 09:00):"));
        awayEdit = edit(cfg.awayMessage, true);
        card.addView(awayEdit);

        LinearLayout times = row();
        startBtn = button("", v -> pickTime(true));
        endBtn = button("", v -> pickTime(false));
        times.addView(label("Das "));
        times.addView(startBtn);
        times.addView(label("  às "));
        times.addView(endBtn);
        card.addView(times);
        updateTimeButtons();

        LinearLayout days1 = row();
        LinearLayout days2 = row();
        for (int i = 0; i < 7; i++) {
            dayChecks[i] = check(DAY_NAMES[i], (cfg.daysMask & (1 << i)) != 0);
            (i < 4 ? days1 : days2).addView(dayChecks[i]);
        }
        card.addView(hint("Dias de funcionamento:"));
        card.addView(days1);
        card.addView(days2);
    }

    private void buildFilters(LinearLayout root) {
        LinearLayout card = card(root, "Filtros");
        ignoreGroupsCheck = check("Ignorar grupos", cfg.ignoreGroups);
        card.addView(ignoreGroupsCheck);

        card.addView(hint("Quem recebe respostas:"));
        RadioGroup g = new RadioGroup(this);
        contactsAll = radio("Todos os contatos");
        contactsOnly = radio("Somente os contatos da lista");
        contactsExcept = radio("Todos, exceto os da lista");
        g.addView(contactsAll);
        g.addView(contactsOnly);
        g.addView(contactsExcept);
        (cfg.contactMode == Config.CONTACTS_ONLY_LIST ? contactsOnly
                : cfg.contactMode == Config.CONTACTS_EXCEPT_LIST ? contactsExcept : contactsAll)
                .setChecked(true);
        card.addView(g);

        card.addView(hint("Lista (um por linha): nome como aparece no WhatsApp ou número de telefone."));
        contactList = edit(cfg.contactList, true);
        contactList.setHint("Ex.: Maria Silva\n11 98765-4321");
        card.addView(contactList);

        card.addView(hint("Não repetir a mensagem padrão para o mesmo contato por (minutos, 0 = sempre responde):"));
        cooldownEdit = edit(String.valueOf(cfg.cooldownMinutes), false);
        cooldownEdit.setInputType(InputType.TYPE_CLASS_NUMBER);
        card.addView(cooldownEdit);

        card.addView(button("Salvar configurações", v -> {
            readForm();
            cfg.save(this);
            Toast.makeText(this, "Salvo!", Toast.LENGTH_SHORT).show();
        }));
    }

    private void buildTest(LinearLayout root) {
        LinearLayout card = card(root, "Testar sem o WhatsApp");
        card.addView(hint("Simule uma conversa: envie uma mensagem, veja a resposta e depois envie a próxima "
                + "(ex.: o número do setor). Não afeta as conversas reais."));
        testName = edit("", false);
        testName.setHint("Nome do contato");
        card.addView(testName);
        testMsg = edit("", true);
        testMsg.setHint("Mensagem recebida");
        card.addView(testMsg);
        testResult = new TextView(this);
        testResult.setPadding(0, dp(8), 0, 0);
        testResult.setTextSize(15);
        LinearLayout r = row();
        r.addView(button("Enviar teste", v -> runTest()));
        r.addView(button("Recomeçar conversa", v -> {
            String n = testName.getText().toString().trim();
            Config.clearFlow(this, "teste:" + n);
            Config.setLastReply(this, "teste:" + n, 0);
            testResult.setText("Conversa de teste recomeçada.");
        }));
        card.addView(r);
        card.addView(testResult);
    }

    private void buildLog(LinearLayout root) {
        LinearLayout card = card(root, "Histórico de respostas");
        card.addView(hint("✅ respostas enviadas  ·  ⏸️ mensagens em que o app decidiu não responder, com o motivo."));
        logText = new TextView(this);
        logText.setTextSize(14);
        card.addView(logText);
        card.addView(button("Limpar histórico", v -> {
            Config.clearLog(this);
            logText.setText(Config.getLog(this));
        }));
    }

    // ================= Ações =================

    private void refreshStatus() {
        boolean access = hasNotificationAccess();
        String s;
        if (!access) {
            s = "⚠️ Falta liberar o acesso às notificações para o app ler o WhatsApp.";
        } else if (!enabledSwitch.isChecked()) {
            s = "⏸️ Acesso liberado, mas as respostas estão desligadas.";
        } else {
            s = "✅ Funcionando. Respondendo mensagens do WhatsApp e do WhatsApp Business.";
        }
        statusText.setText(s);
        accessButton.setVisibility(access ? View.GONE : View.VISIBLE);
    }

    private boolean hasNotificationAccess() {
        String flat = Settings.Secure.getString(getContentResolver(), "enabled_notification_listeners");
        return flat != null && flat.contains(getPackageName());
    }

    private void refreshRules() {
        rulesBox.removeAllViews();
        if (cfg.rules.isEmpty()) {
            rulesBox.addView(hint("Nenhuma palavra-chave cadastrada."));
        }
        for (int i = 0; i < cfg.rules.size(); i++) {
            final int idx = i;
            Config.Rule r = cfg.rules.get(i);
            LinearLayout item = new LinearLayout(this);
            item.setOrientation(LinearLayout.VERTICAL);
            item.setPadding(dp(10), dp(8), dp(10), dp(8));
            GradientDrawable bg = new GradientDrawable();
            bg.setColor(AZUL_CLARO);
            bg.setCornerRadius(dp(8));
            item.setBackground(bg);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.bottomMargin = dp(8);
            item.setLayoutParams(lp);

            TextView k = new TextView(this);
            k.setText("🔑 " + r.keywords);
            k.setTypeface(Typeface.DEFAULT_BOLD);
            k.setTextSize(15);
            k.setTextColor(MARINHO);
            TextView rep = new TextView(this);
            rep.setText("↳ " + r.reply);
            rep.setTextSize(14);
            item.addView(k);
            item.addView(rep);
            item.setOnClickListener(v -> editRule(idx));
            rulesBox.addView(item);
        }
    }

    private void editRule(int index) {
        boolean isNew = index < 0;
        Config.Rule r = isNew ? new Config.Rule("", "") : cfg.rules.get(index);

        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(20), dp(8), dp(20), 0);
        EditText kw = edit(r.keywords, false);
        kw.setHint("Palavras-chave (ex.: preço, valor)");
        EditText rep = edit(r.reply, true);
        rep.setHint("Resposta (pode usar {nome})");
        box.addView(kw);
        box.addView(rep);

        AlertDialog.Builder b = new AlertDialog.Builder(this)
                .setTitle(isNew ? "Nova palavra-chave" : "Editar palavra-chave")
                .setView(box)
                .setPositiveButton("Salvar", (d, w) -> {
                    String k = kw.getText().toString().trim();
                    String t = rep.getText().toString().trim();
                    if (k.isEmpty() || t.isEmpty()) {
                        Toast.makeText(this, "Preencha a palavra-chave e a resposta.", Toast.LENGTH_SHORT).show();
                        return;
                    }
                    if (isNew) {
                        cfg.rules.add(new Config.Rule(k, t));
                    } else {
                        r.keywords = k;
                        r.reply = t;
                    }
                    readForm();
                    cfg.save(this);
                    refreshRules();
                })
                .setNegativeButton("Cancelar", null);
        if (!isNew) {
            b.setNeutralButton("Excluir", (d, w) -> {
                cfg.rules.remove(index);
                readForm();
                cfg.save(this);
                refreshRules();
            });
        }
        b.show();
    }

    private void pickTime(boolean start) {
        int m = start ? cfg.startMinute : cfg.endMinute;
        new TimePickerDialog(this, (view, h, min) -> {
            if (start) cfg.startMinute = h * 60 + min;
            else cfg.endMinute = h * 60 + min;
            updateTimeButtons();
        }, m / 60, m % 60, true).show();
    }

    private void updateTimeButtons() {
        startBtn.setText(fmt(cfg.startMinute));
        endBtn.setText(fmt(cfg.endMinute));
    }

    private void runTest() {
        readForm();
        String name = testName.getText().toString().trim();
        String msg = testMsg.getText().toString().trim();
        if (name.isEmpty() || msg.isEmpty()) {
            testResult.setText("Preencha o nome e a mensagem.");
            return;
        }
        String key = "teste:" + name;
        long last = Config.getLastReply(this, key);
        Config.FlowState flow = Config.getFlow(this, key);
        ReplyEngine.Decision d = ReplyEngine.decide(cfg, name, msg, false, Calendar.getInstance(), last, flow);
        if (d.newState != null) Config.setFlow(this, key, d.newState);
        if (d.reply != null && d.isDefault) Config.setLastReply(this, key, System.currentTimeMillis());
        testMsg.setText("");
        StringBuilder sb = new StringBuilder();
        if (d.reply == null) {
            sb.append("❌ Não responderia.\nMotivo: ").append(d.reason);
        } else {
            sb.append("✅ Responderia (").append(d.reason).append("):\n\n").append(d.reply);
        }
        if (!cfg.enabled) sb.append("\n\n(Atenção: as respostas automáticas estão desligadas.)");
        testResult.setText(sb.toString());
    }

    private void readForm() {
        if (enabledSwitch == null) return;
        cfg.enabled = enabledSwitch.isChecked();
        cfg.menuEnabled = menuCheck.isChecked();
        cfg.courtesyEnabled = courtesyCheck.isChecked();
        cfg.greetingReply = greetingEdit.getText().toString();
        cfg.thanksReply = thanksEdit.getText().toString();
        cfg.menuHeader = menuHeader.getText().toString();
        cfg.listHeader = listHeaderEdit.getText().toString();
        cfg.fallbackEnabled = fallbackCheck.isChecked();
        cfg.fallbackText = fallbackTextEdit.getText().toString();
        cfg.clarifyText = clarifyEdit.getText().toString();
        cfg.fallbackDept = fallbackDeptEdit.getText().toString().trim();
        cfg.moreHelpReply = moreHelpEdit.getText().toString();
        try {
            cfg.menuRestartMinutes = Math.max(0, Integer.parseInt(menuRestart.getText().toString().trim()));
        } catch (NumberFormatException e) {
            cfg.menuRestartMinutes = 0;
        }
        cfg.defaultEnabled = defaultCheck.isChecked();
        cfg.defaultMessage = defaultMsg.getText().toString();
        cfg.pendingEnabled = pendingCheck.isChecked();
        cfg.pendingReply = pendingEdit.getText().toString();
        cfg.scheduleEnabled = scheduleCheck.isChecked();
        cfg.scheduleMode = modeInside.isChecked() ? Config.SCHEDULE_INSIDE
                : modeOutside.isChecked() ? Config.SCHEDULE_OUTSIDE : Config.SCHEDULE_AWAY;
        cfg.awayMessage = awayEdit.getText().toString();
        cfg.contactAsNumber = contactNumberCheck.isChecked();
        int mask = 0;
        for (int i = 0; i < 7; i++) if (dayChecks[i].isChecked()) mask |= (1 << i);
        cfg.daysMask = mask;
        cfg.ignoreGroups = ignoreGroupsCheck.isChecked();
        cfg.contactMode = contactsOnly.isChecked() ? Config.CONTACTS_ONLY_LIST
                : contactsExcept.isChecked() ? Config.CONTACTS_EXCEPT_LIST : Config.CONTACTS_ALL;
        cfg.contactList = contactList.getText().toString();
        try {
            cfg.cooldownMinutes = Math.max(0, Integer.parseInt(cooldownEdit.getText().toString().trim()));
        } catch (NumberFormatException e) {
            cfg.cooldownMinutes = 0;
        }
    }

    // ================= Componentes visuais =================

    /** Seção com título que abre/fecha ao tocar (fechada por padrão, exceto o Status). */
    private LinearLayout card(LinearLayout root, String title) {
        boolean open = title.equals("Status");

        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding(0, dp(18), 0, dp(6));

        TextView t = new TextView(this);
        t.setText(title);
        t.setTextSize(18);
        t.setTypeface(Typeface.DEFAULT_BOLD);
        t.setTextColor(MARINHO);
        t.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView arrow = new TextView(this);
        arrow.setText(open ? "▾" : "▸");
        arrow.setTextSize(22);
        arrow.setTextColor(MARINHO);
        arrow.setPadding(dp(12), 0, dp(4), 0);
        arrow.setContentDescription(open ? "Fechar seção" : "Abrir seção");

        header.addView(t);
        header.addView(arrow);
        root.addView(header);

        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setPadding(dp(14), dp(12), dp(14), dp(12));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(CARTAO);
        bg.setCornerRadius(dp(12));
        bg.setStroke(dp(1), BORDA);
        c.setBackground(bg);
        c.setVisibility(open ? View.VISIBLE : View.GONE);
        root.addView(c);

        sections.add(c);
        arrows.add(arrow);
        header.setOnClickListener(v -> {
            boolean show = c.getVisibility() != View.VISIBLE;
            // Fecha todas as seções e abre só a escolhida
            for (int i = 0; i < sections.size(); i++) {
                sections.get(i).setVisibility(View.GONE);
                arrows.get(i).setText("▸");
                arrows.get(i).setContentDescription("Abrir seção");
            }
            if (show) {
                c.setVisibility(View.VISIBLE);
                arrow.setText("▾");
                arrow.setContentDescription("Fechar seção");
                header.post(() -> scroll.smoothScrollTo(0, header.getTop()));
            }
        });
        return c;
    }

    private TextView hint(String s) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(13);
        t.setTextColor(TEXTO_APOIO);
        t.setPadding(0, dp(6), 0, dp(4));
        return t;
    }

    private TextView label(String s) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(15);
        return t;
    }

    private CheckBox check(String s, boolean on) {
        CheckBox c = new CheckBox(this);
        c.setText(s);
        c.setChecked(on);
        return c;
    }

    private RadioButton radio(String s) {
        RadioButton r = new RadioButton(this);
        r.setId(View.generateViewId());
        r.setText(s);
        return r;
    }

    private EditText edit(String value, boolean multiLine) {
        EditText e = new EditText(this);
        e.setText(value);
        if (multiLine) {
            e.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE
                    | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
            e.setMinLines(2);
            e.setGravity(Gravity.TOP | Gravity.START);
        } else {
            e.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_WORDS);
            e.setSingleLine(true);
        }
        return e;
    }

    private Button button(String s, View.OnClickListener l) {
        Button b = new Button(this);
        b.setText(s);
        b.setAllCaps(false);
        b.setTextColor(Color.WHITE);
        GradientDrawable bb = new GradientDrawable();
        bb.setColor(AZUL);
        bb.setCornerRadius(dp(8));
        b.setBackground(bb);
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        blp.topMargin = dp(6);
        blp.bottomMargin = dp(6);
        blp.rightMargin = dp(6);
        b.setLayoutParams(blp);
        b.setPadding(dp(14), 0, dp(14), 0);
        b.setOnClickListener(l);
        return b;
    }

    private LinearLayout row() {
        LinearLayout r = new LinearLayout(this);
        r.setOrientation(LinearLayout.HORIZONTAL);
        r.setGravity(Gravity.CENTER_VERTICAL);
        return r;
    }

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }

    private static String fmt(int minutes) {
        return String.format(Locale.ROOT, "%02d:%02d", minutes / 60, minutes % 60);
    }
}
