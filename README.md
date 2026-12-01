# ControlAR Monitor

Aplicativo de PC, **somente leitura**, que lê o ESP32 mestre ControlAR pela RS-485 (Modbus RTU) e mostra as válvulas em cards. Ele nunca escreve no mestre: o código só sabe montar as funções Modbus 03 e 04.

Situação: **Etapa 3 do plano** (projeto inicial). Já funciona com o mestre simulado. A leitura do mestre real está pronta, mas só vai ser validada na bancada (Etapa 2). Relatórios .txt entram na Etapa 6.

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

Compila os três módulos e roda os testes automáticos (29 testes). Tem que terminar com `BUILD SUCCESS`.

## Executar

```
mvn -pl controlar-app javafx:run
```

1. Em **Porta**, escolha `Simulador (sem hardware)` para ver o app sem nada ligado, ou a porta COM do adaptador USB/RS-485.
2. Confira **BaudRate** (padrão 19200) e **Device ID** (o endereço do mestre; o de fábrica é 201, o nosso é 101).
3. Escolha quantas **válvulas** o mestre tem (1 a 20) e clique em **Conectar**.

O simulador mostra de propósito todos os estados do card: válvula 4 com erro, 7 sem comunicação, 9 em manual local e 12 em standby. De vez em quando ele simula um timeout.


## Como o projeto está organizado

| Módulo | O que tem | Depende de |
|---|---|---|
| `controlar-core` | Modelo (leitura, varredura, configuração serial), mapa de registradores, códigos de erro, `ServicoLeitura` (thread de leitura e reconexão) e a interface `FonteDeDados` | nada |
| `controlar-comms` | Modbus RTU somente leitura (`QuadroModbus`, `ClienteModbusRtu`), porta serial (`CanalJSerialComm`), `FonteModbusRtu` (mestre real) e `FonteSimulada` | core, jSerialComm |
| `controlar-app` | Interface JavaFX: barra de conexão, cards, barra de estado | core, comms, JavaFX |

A interface só conhece `FonteDeDados`. Trocar o simulador pelo mestre real não muda nada na tela.

A leitura roda numa thread própria (`ServicoLeitura`) e manda os resultados para a tela com `Platform.runLater`, então a janela não trava quando o mestre não responde. Se a porta cair (adaptador USB removido), o app tenta reconectar sozinho a cada intervalo.

## Mapa de registradores

O mapa fica em `controlar-core/src/main/resources/registradores.properties` e é **preliminar** (tirado do firmware do mestre rev2_4). Para trocar sem recompilar:

- copie o arquivo para a pasta de onde o app é executado e edite, ou
- rode com `-Dcontrolar.mapa=C:\caminho\registradores.properties`.

O app recusa qualquer registrador fora de 30001 a 39999, então não há como apontar para os registradores de comando (4xxxx).

Cada varredura faz 4 requisições, uma por bloco (erro, posição, temperatura, setpoint), com todas as válvulas do ciclo. O tempo em ms no card é o tempo da varredura inteira.

## O que validar na Etapa 2

- Função de leitura: o padrão é **03** (a que a documentação do mestre cita). Se o mestre recusar, trocar para 04 em `ConfiguracaoSerial.padrao`. A configuração avançada (Etapa 4) vai permitir escolher na tela.
- `endereco.referencia=30001`: o registrador 30001 é enviado como endereço 0, igual ao ModScan. Confirmar comparando com o ModScan.
- Escala e sinal da temperatura, e a lista de códigos de erro 1 a 6.

## Versões

Versão no formato MAJOR.MINOR.PATCH, definida no `pom.xml` da raiz. Ela aparece no título da janela e vai nos relatórios.
