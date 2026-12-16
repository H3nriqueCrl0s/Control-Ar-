# ControlAR Monitor

Aplicativo de PC que lê o ESP32 mestre ControlAR pela RS-485 (Modbus RTU), mostra as válvulas em cards e permite enviar o setpoint de uma válvula. A leitura usa as funções 03/04; a única escrita é o setpoint (função 06, registradores 40001 a 40020), sempre com confirmação do operador.

Situação: **Etapas 4 e 6 do plano** com dados simulados (interface, ciclo de monitoramento e relatórios .txt). A leitura do mestre real está pronta, mas só vai ser validada na bancada (Etapas 2 e 5).

## Pré-requisitos

| Ferramenta | Versão | Onde baixar |
|---|---|---|
| JDK | 25 (Temurin recomendado) | https://adoptium.net |
| Maven | 3.9 ou mais novo | https://maven.apache.org/download.cgi |

O JavaFX e o jSerialComm são baixados pelo Maven na primeira compilação (precisa de internet nessa hora).

Confira no terminal:

```
java -version     (deve mostrar 25)
mvn -version      (deve mostrar Java version: 25)
```

## Compilar e testar

Na pasta deste README:

```
mvn clean install
```

Compila os três módulos e roda os testes automáticos (40 testes). Tem que terminar com `BUILD SUCCESS`.

## Executar

```
mvn -pl controlar-app javafx:run
```

1. Em **Porta**, escolha `Simulador (sem hardware)` para ver o app sem nada ligado, ou a porta COM do adaptador USB/RS-485.
2. Confira **BaudRate** (padrão 19200) e **Device ID** (o endereço do mestre; o de fábrica é 201, o nosso é 101).
3. Escolha quantas **válvulas** o mestre tem (1 a 20) e clique em **Conectar**.

O simulador mostra de propósito todos os estados do card: válvula 4 com erro, 7 sem comunicação, 9 em manual local e 12 em standby.

### Telas

- **Home:** um card por válvula com setpoint, posição, temperatura, código de erro, hora e tempo de resposta (ms). No campo **NS** de cada card vai o número de série de 4 dígitos (zeros à esquerda são mantidos; com menos de 4 dígitos o campo fica laranja). A barra de baixo mostra o estado da conexão, um resumo (ok, com erro, sem comunicação) e o tempo da última leitura.
- **Configuração avançada:** paridade, data bits, stop bits, timeout, tentativas, intervalo entre leituras e função de leitura (03 ou 04), com botão **Restaurar padrão**. Esses campos travam enquanto está conectado. A tela mostra também o mapa de registradores em uso.

### Visual e tema

A tela tem um menu lateral (**Visão Geral** e **Configurações**). A Visão Geral junta a conexão com o mestre, as informações do mestre, os cards das válvulas, o **Controle da Válvula** e o **Log de Eventos**. O botão no pé do menu alterna entre tema **escuro** e **claro**; a escolha fica salva para a próxima vez.

| Tema escuro | Tema claro |
|---|---|
| ![Tema escuro](docs/previa_tema_escuro.png) | ![Tema claro](docs/previa_tema_claro.png) |

Cada card mostra Online (mestre falando com a válvula) ou Offline (erro 7), setpoint, posição, temperatura, modo (Automático, Manual local ou Simulação), erros, nº de série e há quanto tempo o dado mudou. Clicar num card escolhe a válvula no Controle da Válvula. O Log de Eventos mostra conexão, falhas de comunicação, setpoints enviados e mudanças de erro, setpoint e posição (só na tela, até 1000 linhas).

### Enviar setpoint

Com o app conectado, escolha a válvula no **Controle da Válvula** (ou clique no card), digite o setpoint ou use um atalho (25, 50, 75, 100 %, Standby, Reset erros), clique em **Enviar Setpoint** e confirme na janela que aparece. O app escreve no registrador 40001 + (válvula − 1) do mestre (função 06) e o mestre repassa pelo LoRa. Valores aceitos, os mesmos do firmware rev2_4:

- **1 a 100**: setpoint em %;
- **150**: standby; **199**: reset de erros; **250**: reset do erro 6.

O app recusa 0 e 200 (o mestre ignora o 0 e recusa o 200, que coloca a válvula em setup). O card mostra "Setpoint X enviado às HH:MM:SS" quando o mestre confirma o recebimento, ou o motivo da falha. Isso confirma que o mestre recebeu, não que a válvula já chegou lá: acompanhe pela posição e pelo "mudou há". Com o mestre em **simulação** (códigos 20 a 27) ele ignora setpoint vindo do Modbus, e a confirmação avisa. Durante um ciclo, cada envio vai para o relatório da válvula, com horário e resultado.

### Ciclo de monitoramento e relatórios

1. Conecte e clique em **Iniciar ciclo**.
2. Informe o operador, a duração em minutos (ou marque **Até eu encerrar**), a pasta dos relatórios e o nº de série de 4 dígitos das válvulas que entram no ciclo. Só as válvulas com nº de série entram. O app não deixa começar com nº de série incompleto ou repetido.
3. Durante o ciclo, uma faixa azul mostra o tempo, quantas leituras foram gravadas e a pasta. Os nº de série ficam travados. Todas as leituras, inclusive as falhas, são gravadas com data, hora e tempo de resposta.
4. O ciclo termina sozinho na duração escolhida, ou em **Encerrar ciclo**. Desconectar ou fechar o app também encerra e grava os relatórios.

Cada válvula do ciclo gera um arquivo `NS<série>_<AAAAMMDD>_<HHMMSS>.txt` (UTF-8). Um arquivo nunca sobrescreve outro: se o nome já existe, vira `_2`, `_3`. O relatório sai **INCOMPLETO**, com o motivo, quando o ciclo é encerrado antes da duração planejada ou quando a válvula não teve nenhuma leitura válida. Veja um exemplo em [docs/exemplo_relatorio_NS0009.txt](docs/exemplo_relatorio_NS0009.txt).

| Início do ciclo | Ciclo em andamento | Fim do ciclo |
|---|---|---|
| ![Diálogo](docs/previa_dialogo_ciclo.png) | ![Ciclo](docs/previa_ciclo.png) | ![Fim](docs/previa_fim_ciclo.png) |

### Testar os estados de falha com o simulador

Em **Configuração avançada > Simulador**, com o app conectado:

- **Falhas de comunicação (%):** chance de cada leitura dar timeout (padrão 3 %).
- **Simular mestre desligado:** todas as leituras dão timeout. Os cards ficam cinza com "Sem resposta do mestre (timeout)", mantendo os últimos valores, e a barra mostra "mestre não responde". Ao desmarcar, tudo volta sozinho na próxima leitura.

| Normal | Mestre sem resposta | Configuração avançada |
|---|---|---|
| ![Home](docs/previa_simulador.png) | ![Sem resposta](docs/previa_sem_resposta.png) | ![Configuração](docs/previa_configuracao.png) |


## Atualizar firmware das válvulas (tela Firmware)

O menu **⬆ Firmware** envia um `.bin` para uma válvula pelo Wi-Fi dela, do mesmo jeito que a página
`/serverIndex` da válvula faz:

1. Coloque a válvula em **modo setup** (pela página do mestre ou na própria válvula). O app não faz isso
   pelo RS-485: o mestre recusa o setpoint 200 pelo Modbus. A válvula cria a rede `VALVULA_<n>`.
2. Escolha o arquivo. O app confere se o nome começa com `valvula_`, termina em `.bin` e é uma imagem
   de ESP32 (use o `.bin`, não o `.merged.bin`).
3. Escolha a válvula e clique em **Atualizar válvula**. O app entra na rede `VALVULA_<n>` (via
   `netsh wlan` no Windows), acha a página na porta 8082, envia o arquivo com barra de progresso e
   devolve o PC para a rede Wi-Fi de antes, mesmo se der erro.
4. Se o app estiver conectado ao mestre, ele espera a válvula voltar a aparecer no card (até 3 min).

Cada tentativa vai para o log de eventos e para `atualizacoes_firmware.txt` na pasta dos relatórios.

**Ler ciclos da válvula** (mesma tela): com a válvula em modo setup, o app entra na rede `VALVULA_<n>`,
baixa o relatório `/?acao=baixar_logs` (porta 80) e tira dele `CICLOS TOTAIS` e `VERSAO FIRMWARE`. O card
mostra os ciclos com a data da leitura e, quando o mestre não informa a versão, a versão lida da válvula.
Os valores ficam guardados entre aberturas do app. Esses dados não passam pelo LoRa nem pelo mestre.

## Sinal das válvulas (botão "Atualizar sinal")

O sinal (qualidade, RSSI e SNR) não passa pelo Modbus; o mestre só mostra no dashboard web. O botão
**📶 Atualizar sinal**, no topo dos cards, entra na rede Wi-Fi `ControlAr_M<ID>` do mestre (modo normal,
sem reiniciar), lê `/dados_ranking` na porta 8082 e volta para o Wi-Fi de antes. Se o mestre estiver
em modo setup, só aparece a rede `CONTROLADOR_<ID>`; aí o app lê a mesma tabela em
`http://192.168.4.1/?acao=dados_ranking`. Cada card mostra o ID da
válvula no mestre e a classificação do dashboard (MUITO BOA/BOA em verde, RAZOÁVEL em amarelo, RUIM em
vermelho), com RSSI, SNR e a hora. O botão **⏱ Auto** (ou Configurações → Wi-Fi do mestre) liga a leitura automática a cada N minutos:
os mestres conectados são lidos um de cada vez, e as falhas vão só para o log.
Na mesma visita o app lê a versão do firmware do mestre no cabeçalho do TXT de registradores dele
(`/exportar_reg_leitura`); ela aparece em Informações do Mestre → Firmware quando o Modbus não informa a versão. A senha da rede do mestre já vem preenchida (pode ser trocada em Configurações).
Fora do Windows (ou com `-Dcontrolar.firmware.simulado=true`) o Wi-Fi e o envio são simulados.

### Vários mestres ao mesmo tempo

O menu lateral tem **Mestre 1**, **Mestre 2** e **Mestre 3**. Cada um tem sua conexão (porta, baud, Device ID,
quantidade de válvulas), cards, controle, log e ciclo, e todos leem ao mesmo tempo. O ponto ao lado do nome mostra o
estado (verde conectado, amarelo reconectando, vermelho sem resposta). Mestres em COMs diferentes leem em paralelo;
mestres no mesmo barramento RS-485 (mesma COM, IDs diferentes) dividem a porta, uma pergunta de cada vez, e precisam
usar o mesmo baud. A porta, o baud, o ID e as válvulas de cada mestre ficam salvos. A página Firmware usa o mestre
escolhido no topo dela; o Wi-Fi do PC (sinal, modo setup, firmware das válvulas) atende um mestre por vez.

#### Três mestres num conversor USB/RS-485 só

1. Cada mestre precisa de um **ID Modbus diferente** (ex.: 120, 105 e 109) e todos no mesmo baud (19200 8N1).
2. Ligação em linha (barramento), não em estrela: conversor → mestre A → mestre B → mestre C.
   **A com A, B com B** em todos. Alguns conversores escrevem D+/D- ou 485+/485-, e cada fabricante chama
   de um jeito: se nenhum mestre responder, inverta os dois fios no conversor (não estraga nada).
   Se o conversor tiver GND/referência, passe também um terceiro fio de referência.
3. **Resistor de 120 Ω entre A e B só nas duas pontas** do cabo (no conversor e no último mestre). Os do meio ficam sem.
   Se o conversor ou o mestre já tiver jumper de terminação, use o jumper em vez do resistor.
4. No app: Mestre 1, 2 e 3 na **mesma COM**, cada um com seu Device ID, e Conectar em cada um.
   O log mostra "COMx dividida com Mestre N".

Como o app usa o barramento: a porta abre uma vez só; os mestres se revezam (um pergunta, espera a resposta e
deixa a linha em silêncio alguns milissegundos antes do próximo). Um mestre desligado ou com fio solto dá
"sem resposta" só no card dele; depois de 3 falhas seguidas o app passa a perguntar a ele a cada 10 s, para não
atrasar os outros, e volta ao ritmo normal assim que ele responde. Se o conversor USB for tirado e posto de
novo, cada mestre reconecta sozinho.

O sinal das válvulas vem do Wi-Fi de cada mestre (`ControlAr_M120`, `ControlAr_M105`...) e o PC só fica numa rede
por vez: no automático o app visita um mestre de cada vez e o topo dos cards mostra qual está sendo lido
("lendo este mestre" / "Wi-Fi no Mestre N, este vem na fila"). A leitura Modbus pelo cabo continua normal durante isso.

### Modo setup de todas as válvulas

Na aba Firmware, **Enviar modo setup a todas** usa o botão ENVIAR MODO SETUP da página do mestre
(`http://192.168.4.1/?acao=setup`, rede `CONTROLADOR_<ID>`): o mestre manda todas as válvulas cadastradas para
modo setup. **Retirar modo setup** usa `?acao=retirarSetup`. O app pede confirmação, entra no Wi-Fi do mestre,
confere o estado na tela de registradores e volta para a rede de antes. Só funciona com o mestre em modo setup.

### Tirar cada válvula do modo setup pelo Wi-Fi dela

Na mesma aba, **Sair do modo setup** (válvula escolhida) e **Sair do setup de todas…** (todas as redes
`VALVULA_<n>` que o PC está vendo) entram no Wi-Fi de cada válvula e fazem o mesmo que o menu **Sair** →
**SIM, INICIAR VÁLVULA** da página dela (`http://192.168.4.1/?acao=sair` e depois `?acao=modomesh`, firmware
valvula_v3_4). A válvula grava o modo operação e reinicia. O app confirma pela resposta "REINICIALIZANDO" ou
pela queda da rede, uma válvula por vez, e volta para a rede de antes. Se o motor estiver se movendo, a
válvula recusa (o app avisa). Não precisa do mestre em modo setup.

## Instalador Windows

O operador não precisa instalar Java: o instalador traz o runtime junto.

### Baixar pronto (GitHub)

Todo push na `main`, toda tag `v*` e todo PR rodam o workflow **Build e instalador** (aba *Actions* do repositório). No fim da execução, em *Artifacts*, baixe **ControlAR-Monitor-Windows**. Ele tem:

- `ControlAR Monitor-<versão>.msi`: instalador. Instala só para o usuário atual (não pede senha de administrador), cria atalho no menu Iniciar (pasta WBM) e na área de trabalho. Uma versão nova substitui a antiga.
- `ControlAR-Monitor-<versão>-portatil.zip`: versão que roda sem instalar. Descompacte e abra `ControlAR Monitor.exe`.

O Windows pode mostrar o aviso do SmartScreen porque o instalador não é assinado. Clique em *Mais informações* e *Executar assim mesmo*.

### Gerar no próprio PC

Precisa de JDK 25, Maven e, para o `.msi`, do WiX Toolset (3.14, ou 5 instalado com `dotnet tool install --global wix --version 5.0.2` mais as extensões `WixToolset.Util.wixext/5.0.2` e `WixToolset.UI.wixext/5.0.2`). No PowerShell, na pasta do projeto:

```
powershell -ExecutionPolicy Bypass -File instalador\gerar-instalador.ps1
powershell -ExecutionPolicy Bypass -File instalador\gerar-instalador.ps1 -Tipo app-image -PularBuild
```

O resultado fica em `instalador\build\saida`. A versão do instalador vem do `pom.xml` raiz, sem o `-SNAPSHOT`.

## Como o projeto está organizado

| Módulo | O que tem | Depende de |
|---|---|---|
| `controlar-core` | Modelo (leitura, varredura, configuração serial), mapa de registradores, códigos de erro, `ServicoLeitura` (thread de leitura e reconexão) e a interface `FonteDeDados` | nada |
| `controlar-comms` | Modbus RTU: leitura 03/04 e escrita do setpoint 06 (`QuadroModbus`, `ClienteModbusRtu`), porta serial (`CanalJSerialComm`), `FonteModbusRtu` (mestre real) e `FonteSimulada` | core, jSerialComm |
| `controlar-app` | Interface JavaFX: barra de conexão, cards, barra de estado | core, comms, JavaFX |

A interface só conhece `FonteDeDados`. Trocar o simulador pelo mestre real não muda nada na tela.

A leitura roda numa thread própria (`ServicoLeitura`) e manda os resultados para a tela com `Platform.runLater`, então a janela não trava quando o mestre não responde. Se a porta cair (adaptador USB removido), o app tenta reconectar sozinho a cada intervalo.

## Mapa de registradores

O mapa fica em `controlar-core/src/main/resources/registradores.properties` e é **preliminar** (tirado do firmware do mestre rev2_4). Para trocar sem recompilar:

- copie o arquivo para a pasta de onde o app é executado e edite, ou
- rode com `-Dcontrolar.mapa=C:\caminho\registradores.properties`.

O mapa de leitura recusa qualquer registrador fora de 30001 a 39999. A escrita fica fixa no setpoint (40001 a 40020, `ComandoSetpoint`) e não é configurável.

Cada varredura faz 4 requisições, uma por bloco (erro, posição, temperatura, setpoint), com todas as válvulas do ciclo. O tempo em ms no card é o tempo da varredura inteira.

## O que validar na Etapa 2

- Função de leitura: o padrão é **04** (Read Input Registers). Confirmado no mestre real em 30/11/2026: a biblioteca Modbus do mestre entrega os registradores 3xxxx só pela função 04. Com a 03 ela devolve a área 4xxxx (setpoints) e os status das válvulas não aparecem.
- `endereco.referencia=30001`: o registrador 30001 é enviado como endereço 0, igual ao ModScan. Confirmar comparando com o ModScan.
- Escala e sinal da temperatura, e a lista de códigos de erro 1 a 6.

## Versões

Versão no formato MAJOR.MINOR.PATCH, definida no `pom.xml` da raiz. Ela aparece no título da janela e vai nos relatórios.
