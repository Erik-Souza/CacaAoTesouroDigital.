O bloco de código estava fechando cedo porque havia blocos internos com três crases (`````). Usando quatro crases (``````) no delimitador externo, o arquivo Markdown inteiro fica contido dentro de um único bloco sem cortes:

```markdown
# 🗺️ Caça ao Tesouro Digital

Aplicativo Android nativo desenvolvido em Java que transforma espaços físicos em uma trilha interativa baseada em geolocalização (*Geofencing*) e sensores do smartphone. O jogador navega pelo mapa em tempo real até os checkpoints demarcados e resolve desafios práticos utilizando câmera (QR Code), bússola/giroscópio e microfone para desbloquear pistas e acumular pontos.

---

## ✨ Funcionalidades Principais

* **Navegação em Tempo Real (GPS & Geofencing):** Integração com Google Maps SDK e Fused Location Provider para rastrear a posição do jogador e liberar checkpoints apenas quando ele entra no raio de proximidade (`20 metros`).
* **Desafios Multimodais com Sensores Reais:**
  * 📷 **Leitor de QR Code (CameraX + ML Kit):** Escaneamento em tempo real pela câmera traseira para validar códigos escondidos no local.
  * 🧭 **Bússola Mágica (Sensores de Rotação):** Uso do magnetômetro/giroscópio para alinhar o dispositivo ao azimute exato do tesouro.
  * 🎙️ **Selo Sonoro (Microfone):** Medição de decibéis em tempo real para quebrar barreiras sonoras com palmas ou sopros.
* **Sistema de Progresso e Pontuação:** Acompanhamento de checkpoints concluídos, pistas desbloqueadas e pontuação acumulada.
* **Arquitetura Moderna:** Estruturado sob o padrão **MVVM** (*Model-View-ViewModel*) com `ViewBinding`, `LiveData`, carregamento dinâmico de rotas via JSON (`Gson`), preparação para consumo de API REST (`Retrofit`) e persistência local (`Room`).

---

## 🛠️ Tecnologias e Bibliotecas Utilizadas

| Categoria | Tecnologias |
| :--- | :--- |
| **Linguagem & SDK** | Java 17, Android SDK (Min SDK 24 / Target SDK 35) |
| **Interface & Arquitetura** | XML Layouts, Material Design 3, EdgeToEdge, ViewBinding, MVVM (`ViewModel` + `LiveData`) |
| **Mapas & Localização** | Google Play Services Maps (`19.0.0`) & Location (`21.3.0`) |
| **Câmera & Visão Computacional** | AndroidX CameraX (`1.4.0`) + Google ML Kit Barcode Scanning (`17.3.0`) |
| **Rede & Dados** | Retrofit 2, OkHttp, Gson, Room Persistence Library (`2.6.1`) |

---

## 📂 Estrutura do Projeto

```text
app/src/main/
├── assets/
│   └── checkpoints.json          # Definição das rotas, coordenadas e parâmetros dos desafios
├── java/br/com/cacatesouro/
│   ├── data/                     # Repositórios e fontes de dados
│   ├── model/                    # Entidades de domínio (Checkpoint, Jogador)
│   ├── ui/                       # Activities (SplashActivity, MapActivity, DesafioActivity)
│   ├── util/                     # Gerenciamento de sensores físicos (SensorChallengeHelper)
│   └── viewmodel/                # Gerenciamento de estado e regras da interface
└── res/
    └── layout/                   # Telas XML (activity_splash, activity_map, activity_desafio)
```

---

## 📋 Pré-requisitos

* **Android Studio** (Ladybug ou superior)
* **JDK 17** configurado no Gradle
* Dispositivo físico Android (API 24+) **ou** Emulador Android configurado com **Google Play (API 34 ou 35 recomendada)**
* Uma chave de API válida do **Google Maps SDK for Android** gerada no [Google Cloud Console](https://console.cloud.google.com/)

---

## 🚀 Como Configurar e Executar

1. **Clone o repositório:**
   ```bash
   git clone [https://github.com/SEU_USUARIO/CacaAoTesouroDigital.git](https://github.com/SEU_USUARIO/CacaAoTesouroDigital.git)
   cd CacaAoTesouroDigital
   ```

2. **Configure a chave do Google Maps:**
   Na raiz do projeto, abra (ou crie) o arquivo `local.properties` e adicione a sua chave de API:
   ```properties
   MAPS_API_KEY=SUA_CHAVE_DO_GOOGLE_MAPS_AQUI
   ```

3. **Abra e sincronize no Android Studio:**
   * Abra a pasta do projeto no Android Studio.
   * Aguarde a sincronização automática do Gradle finalizar (**Sync Project with Gradle Files**).

4. **Execute o aplicativo:**
   * Conecte um smartphone Android via USB (com depuração ativada) ou inicie um emulador com suporte ao Google Play.
   * Clique em **Run (`▶`)**.
   * Conceda as permissões de **Localização**, **Câmera** e **Microfone** quando solicitadas.
