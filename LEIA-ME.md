# AutoResposta Zap

App Android que responde automaticamente mensagens do **WhatsApp** e do **WhatsApp Business**.
Ele lê as notificações e responde pelo botão "Responder" da própria notificação, sem servidor e sem custo.

## O que ele faz
- **Palavras-chave**: ex.: se a mensagem tiver "preço" ou "valor", envia a tabela. Ignora maiúsculas e acentos.
- **Mensagem padrão**: enviada quando nenhuma palavra-chave combina. `{nome}` vira o primeiro nome do contato.
- **Horário de funcionamento**: responde só fora do expediente (ausência) ou só dentro dele, com escolha dos dias.
- **Filtros**: ignorar grupos; responder a todos, só a uma lista ou a todos exceto uma lista (nome ou número).
- **Sem repetição**: a mensagem padrão não é reenviada ao mesmo contato antes de X minutos.
- **Testar**: simula uma mensagem e mostra o que o app responderia.
- **Histórico**: as últimas 50 respostas enviadas.

---

## Como gerar o APK

### Opção A: pelo GitHub, sem instalar nada (mais fácil)
1. Crie uma conta gratuita em github.com.
2. Clique em **New repository**, dê um nome (ex.: `autoresposta-zap`), deixe **Private** e crie.
3. Na página do repositório, clique em **uploading an existing file** e arraste **todo o conteúdo** desta pasta
   (inclusive a pasta `.github`). Clique em **Commit changes**.
   - Dica: se a pasta `.github` não for enviada (pastas com ponto às vezes ficam ocultas), crie o arquivo
     manualmente: **Add file > Create new file**, nome `.github/workflows/gerar-apk.yml`, e cole o conteúdo.
4. Abra a aba **Actions**. A compilação "Gerar APK" começa sozinha (leva de 3 a 5 minutos).
5. Quando ficar verde ✅, clique nela e baixe **AutoRespostaZap-APK** em "Artifacts". Dentro do .zip está o `app-debug.apk`.

### Opção B: pelo Android Studio
1. Instale o Android Studio (developer.android.com/studio).
2. **File > Open** e escolha esta pasta. Espere a sincronização terminar (na primeira vez demora).
3. Menu **Build > Build App Bundle(s) / APK(s) > Build APK(s)**.
4. Clique em **locate** no aviso que aparece. O arquivo é `app/build/outputs/apk/debug/app-debug.apk`.
   (Ou conecte o celular com a Depuração USB ligada e aperte ▶ Run.)

---

## Instalar e ligar no celular
1. Passe o `app-debug.apk` para o celular e abra. Permita **instalar apps desta fonte** se for pedido.
   O Play Protect pode avisar que o app é desconhecido: toque em **Instalar mesmo assim**.
2. Abra o **AutoResposta Zap** e toque em **Liberar acesso às notificações**. Ative o app na lista.
   - **Android 13 ou mais novo**: se a opção aparecer cinza/bloqueada ("configuração restrita"), vá em
     **Configurações > Apps > AutoResposta Zap > ⋮ (três pontos) > Permitir configurações restritas**, e tente de novo.
3. Toque em **Evitar que o Android feche o app (bateria)** e deixe o app **sem restrição**.
   Em Xiaomi, Samsung e Motorola, também vale ativar "Início automático" / "Não otimizar" para o app.
4. Ligue a chave **Respostas automáticas ligadas**.
5. Peça para alguém mandar uma mensagem e confira o **Histórico**.

## Limitações importantes
- Só responde quando a **notificação aparece**. Conversas silenciadas, notificações do WhatsApp desligadas ou
  a conversa aberta na tela no momento = sem resposta.
- O celular precisa estar ligado e com internet. Não responde pelo WhatsApp Web.
- Em grupos, só responde se você desmarcar "Ignorar grupos".
- Contatos não salvos aparecem como número: nesse caso `{nome}` fica vazio ("Olá! ...").
- Responder automaticamente não é um recurso oficial do WhatsApp. É o mesmo método usado por apps
  populares da Play Store, mas use com moderação (nada de mensagens em massa) para não arriscar a conta.
