package br.com.cacatesouro.util;

import android.Manifest;
import android.annotation.SuppressLint;
import android.content.Context;
import android.content.pm.PackageManager;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.media.AudioFormat;
import android.media.AudioRecord;
import android.media.MediaRecorder;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;

import androidx.annotation.NonNull;
import androidx.core.content.ContextCompat;

import java.util.concurrent.atomic.AtomicBoolean;

import br.com.cacatesouro.R;

/**
 * Lógica dos desafios baseados em sensores:
 *  1) "Bússola Mágica": lê o TYPE_ROTATION_VECTOR (fusão de giroscópio + acelerômetro +
 *     magnetômetro, bem mais estável que integrar o giroscópio cru) e calcula o azimute.
 *  2) "Selo Sonoro": lê o microfone com AudioRecord e calcula o nível em dB.
 *
 * Ciclo de vida: chame {@link #pararTudo()} no onPause() da Activity. Os sensores
 * são desregistrados e o microfone é liberado, evitando vazamentos e gasto de bateria.
 */
public class SensorChallengeHelper implements SensorEventListener {

    // ----------------------------------------------------------------- Listeners

    /** Callbacks da bússola (sempre na thread principal). */
    public interface BussolaListener {
        /**
         * @param azimuteAtual direção atual do aparelho (0-360°, 0 = norte)
         * @param diferenca    azimuteAtual - alvo, em [-180, 180). Negativo = o alvo está à direita.
         * @param alinhado     true se |diferenca| está dentro da tolerância
         */
        void onAzimuteAtualizado(float azimuteAtual, float diferenca, boolean alinhado);

        /** O jogador manteve o alinhamento pelo tempo exigido: baú liberado (chamado uma vez). */
        void onTesouroAlinhado();

        void onErro(@NonNull String mensagem);
    }

    /** Callbacks do microfone (sempre na thread principal). */
    public interface MicrofoneListener {
        void onNivelSom(double decibeis);

        /** O limite foi ultrapassado: selo quebrado (chamado uma vez). */
        void onSeloQuebrado();

        void onErro(@NonNull String mensagem);
    }

    // ---------------------------------------------------------------- Constantes

    private static final float TOLERANCIA_GRAUS = 10f;       // margem de erro do alinhamento
    private static final long TEMPO_ALINHADO_MS = 1500L;     // tempo que precisa segurar alinhado
    private static final float ALFA_FILTRO = 0.15f;          // suavização (0 = muito suave, 1 = sem filtro)

    private static final int TAXA_AMOSTRAGEM_HZ = 44100;     // taxa suportada por todos os aparelhos
    private static final int AMOSTRAS_POR_LEITURA = 1024;    // ~23 ms de áudio por leitura

    // -------------------------------------------------------------------- Estado

    private final Context context;
    private final SensorManager sensorManager;
    private final Handler handlerPrincipal = new Handler(Looper.getMainLooper());

    // Bússola
    private BussolaListener bussolaListener;
    private float azimuteAlvo;
    private final float[] matrizRotacao = new float[9];
    private final float[] orientacao = new float[3];
    private float senoFiltrado, cossenoFiltrado;
    private boolean filtroInicializado;
    private long alinhadoDesdeMs;
    private boolean tesouroLiberado;

    // Microfone
    private AtomicBoolean sessaoMicrofone;   // "true" enquanto a thread de gravação deve rodar
    private Thread threadMicrofone;

    public SensorChallengeHelper(Context context) {
        this.context = context.getApplicationContext();
        this.sensorManager = (SensorManager) this.context.getSystemService(Context.SENSOR_SERVICE);
    }

    /** Libera todos os recursos de sensores. Chamar no onPause(). */
    public void pararTudo() {
        pararBussola();
        pararMicrofone();
    }

    // ===================================================== 1) BÚSSOLA MÁGICA ====

    /**
     * Começa a ler a orientação do aparelho. O jogador deve segurar o celular na
     * horizontal (como uma bússola) e girar até o azimute coincidir com {@code azimuteAlvoGraus}.
     */
    public void iniciarBussola(float azimuteAlvoGraus, @NonNull BussolaListener listener) {
        pararBussola();

        Sensor sensor = (sensorManager == null)
                ? null : sensorManager.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR);
        if (sensor == null) {
            listener.onErro(context.getString(R.string.erro_sensor_rotacao));
            return;
        }

        this.bussolaListener = listener;
        this.azimuteAlvo = ((azimuteAlvoGraus % 360f) + 360f) % 360f;
        this.filtroInicializado = false;
        this.alinhadoDesdeMs = 0;
        this.tesouroLiberado = false;

        // SENSOR_DELAY_UI (~60 ms) é suficiente e gasta menos bateria que GAME/FASTEST
        sensorManager.registerListener(this, sensor, SensorManager.SENSOR_DELAY_UI);
    }

    public void pararBussola() {
        if (sensorManager != null) sensorManager.unregisterListener(this);
        bussolaListener = null;
    }

    @Override
    public void onSensorChanged(SensorEvent evento) {
        if (bussolaListener == null || evento.sensor.getType() != Sensor.TYPE_ROTATION_VECTOR) return;

        // Vetor de rotação -> matriz -> ângulos (orientacao[0] = azimute em radianos)
        SensorManager.getRotationMatrixFromVector(matrizRotacao, evento.values);
        SensorManager.getOrientation(matrizRotacao, orientacao);
        float azimuteRad = orientacao[0];

        // Filtro passa-baixa em seno/cosseno: suaviza o tremor sem bugar na virada 359° -> 0°
        float seno = (float) Math.sin(azimuteRad);
        float cosseno = (float) Math.cos(azimuteRad);
        if (!filtroInicializado) {
            senoFiltrado = seno;
            cossenoFiltrado = cosseno;
            filtroInicializado = true;
        } else {
            senoFiltrado += ALFA_FILTRO * (seno - senoFiltrado);
            cossenoFiltrado += ALFA_FILTRO * (cosseno - cossenoFiltrado);
        }
        float azimute = (float) Math.toDegrees(Math.atan2(senoFiltrado, cossenoFiltrado));
        azimute = (azimute + 360f) % 360f;

        // Menor diferença angular, em [-180, 180)
        float diferenca = ((azimute - azimuteAlvo + 540f) % 360f) - 180f;
        boolean alinhado = Math.abs(diferenca) <= TOLERANCIA_GRAUS;

        // Precisa manter o alinhamento por TEMPO_ALINHADO_MS (evita liberar "sem querer")
        long agora = SystemClock.elapsedRealtime();
        if (alinhado) {
            if (alinhadoDesdeMs == 0) {
                alinhadoDesdeMs = agora;
            } else if (!tesouroLiberado && agora - alinhadoDesdeMs >= TEMPO_ALINHADO_MS) {
                tesouroLiberado = true;
                bussolaListener.onAzimuteAtualizado(azimute, diferenca, true);
                bussolaListener.onTesouroAlinhado();
                return;
            }
        } else {
            alinhadoDesdeMs = 0;
        }
        bussolaListener.onAzimuteAtualizado(azimute, diferenca, alinhado);
    }

    @Override
    public void onAccuracyChanged(Sensor sensor, int precisao) {
        // Não utilizado
    }

    // ======================================================= 2) SELO SONORO ====

    /**
     * Começa a medir o som ambiente. Quando o nível (em dB relativos) ultrapassar
     * {@code limiteDb}, dispara {@link MicrofoneListener#onSeloQuebrado()}.
     *
     * Os valores são dB "relativos" à escala de 16 bits (0 a ~90), NÃO dB SPL calibrados:
     * conversa normal fica por volta de 50-65 e uma palma forte perto do microfone passa de 80.
     * Ajuste o limite no JSON conforme os testes em aparelhos reais.
     */
    @SuppressLint("MissingPermission") // permissão verificada logo abaixo
    public void iniciarMicrofone(double limiteDb, @NonNull MicrofoneListener listener) {
        pararMicrofone();

        if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO)
                != PackageManager.PERMISSION_GRANTED) {
            listener.onErro(context.getString(R.string.erro_microfone_permissao));
            return;
        }

        int tamanhoMinimo = AudioRecord.getMinBufferSize(TAXA_AMOSTRAGEM_HZ,
                AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT);
        if (tamanhoMinimo == AudioRecord.ERROR || tamanhoMinimo == AudioRecord.ERROR_BAD_VALUE) {
            listener.onErro(context.getString(R.string.erro_microfone_init));
            return;
        }

        final AudioRecord gravador;
        try {
            gravador = new AudioRecord(MediaRecorder.AudioSource.MIC, TAXA_AMOSTRAGEM_HZ,
                    AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, tamanhoMinimo * 2);
        } catch (SecurityException | IllegalArgumentException e) {
            listener.onErro(context.getString(R.string.erro_microfone_init));
            return;
        }
        if (gravador.getState() != AudioRecord.STATE_INITIALIZED) {
            gravador.release();
            listener.onErro(context.getString(R.string.erro_microfone_init));
            return;
        }

        // Cada sessão tem a sua própria flag: uma thread antiga nunca "ressuscita" ao reiniciar
        final AtomicBoolean sessao = new AtomicBoolean(true);
        sessaoMicrofone = sessao;
        threadMicrofone = new Thread(() -> lerMicrofone(gravador, limiteDb, listener, sessao), "thread-microfone");
        threadMicrofone.start();
    }

    /** Roda em thread de background: lê o áudio, calcula o RMS e converte para dB. */
    private void lerMicrofone(AudioRecord gravador, double limiteDb,
                              MicrofoneListener listener, AtomicBoolean sessao) {
        short[] buffer = new short[AMOSTRAS_POR_LEITURA];
        try {
            gravador.startRecording();
            while (sessao.get()) {
                int lidos = gravador.read(buffer, 0, buffer.length);
                if (lidos < 0) {   // erro de leitura
                    handlerPrincipal.post(() ->
                            listener.onErro(context.getString(R.string.erro_microfone_leitura)));
                    break;
                }
                if (lidos == 0) continue;

                double somaQuadrados = 0;
                for (int i = 0; i < lidos; i++) {
                    somaQuadrados += (double) buffer[i] * buffer[i];
                }
                double rms = Math.sqrt(somaQuadrados / lidos);
                final double decibeis = rms > 1.0 ? 20.0 * Math.log10(rms) : 0.0;

                handlerPrincipal.post(() -> {
                    if (sessao.get()) listener.onNivelSom(decibeis);
                });

                if (decibeis >= limiteDb) {
                    handlerPrincipal.post(listener::onSeloQuebrado);
                    sessao.set(false);   // encerra a gravação: o selo só quebra uma vez
                }
            }
        } catch (IllegalStateException e) {
            handlerPrincipal.post(() ->
                    listener.onErro(context.getString(R.string.erro_microfone_init)));
        } finally {
            // Sempre libera o microfone, mesmo em caso de erro
            try {
                gravador.stop();
            } catch (IllegalStateException ignorado) {
                // já estava parado
            }
            gravador.release();
        }
    }

    public void pararMicrofone() {
        if (sessaoMicrofone != null) {
            sessaoMicrofone.set(false);
            sessaoMicrofone = null;
        }
        Thread t = threadMicrofone;
        threadMicrofone = null;
        if (t != null && t != Thread.currentThread()) {
            try {
                t.join(500);   // a thread encerra em ~23 ms; o timeout evita travar a UI
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }
    }
}
