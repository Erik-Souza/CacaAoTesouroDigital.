package br.com.cacatesouro.ui;

import android.Manifest;
import android.content.pm.PackageManager;
import android.media.Image;
import android.os.Bundle;
import android.util.Log;
import android.view.View;

import androidx.activity.EdgeToEdge;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.annotation.OptIn;
import androidx.appcompat.app.AppCompatActivity;
import androidx.camera.core.CameraSelector;
import androidx.camera.core.ExperimentalGetImage;
import androidx.camera.core.ImageAnalysis;
import androidx.camera.core.ImageProxy;
import androidx.camera.core.Preview;
import androidx.camera.lifecycle.ProcessCameraProvider;
import androidx.core.content.ContextCompat;
import androidx.core.content.IntentCompat;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;

import com.google.common.util.concurrent.ListenableFuture;
import com.google.mlkit.vision.barcode.BarcodeScanner;
import com.google.mlkit.vision.barcode.BarcodeScannerOptions;
import com.google.mlkit.vision.barcode.BarcodeScanning;
import com.google.mlkit.vision.barcode.common.Barcode;
import com.google.mlkit.vision.common.InputImage;

import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;

import br.com.cacatesouro.R;
import br.com.cacatesouro.databinding.ActivityDesafioBinding;
import br.com.cacatesouro.model.Checkpoint;
import br.com.cacatesouro.util.SensorChallengeHelper;

/**
 * Tela de desafio dinâmica: mostra o painel do sensor exigido pelo checkpoint
 * (QR Code / bússola / microfone). Ao vencer, devolve RESULT_OK para a MapActivity.
 */
public class DesafioActivity extends AppCompatActivity {

    public static final String EXTRA_CHECKPOINT = "extra_checkpoint";
    private static final String TAG = "DesafioActivity";

    private ActivityDesafioBinding binding;
    private Checkpoint checkpoint;
    private SensorChallengeHelper sensorHelper;

    // Câmera / ML Kit
    private ExecutorService cameraExecutor;
    private BarcodeScanner leitorQr;
    private boolean cameraIniciada = false;

    private final AtomicBoolean concluido = new AtomicBoolean(false);
    private boolean permissaoNegada = false;

    private final ActivityResultLauncher<String> pedirPermissao = registerForActivityResult(
            new ActivityResultContracts.RequestPermission(),
            concedida -> {
                // Se concedida, o onResume() (que roda logo depois) inicia o desafio
                if (!concedida) {
                    permissaoNegada = true;
                    binding.txtStatus.setText(R.string.erro_permissao_desafio);
                }
            });

    // ------------------------------------------------------------------ Ciclo de vida

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        EdgeToEdge.enable(this);
        binding = ActivityDesafioBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());

        final int base = (int) (24 * getResources().getDisplayMetrics().density);
        ViewCompat.setOnApplyWindowInsetsListener(binding.getRoot(), (view, insets) -> {
            Insets barras = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            view.setPadding(base + barras.left, base + barras.top, base + barras.right, base + barras.bottom);
            return insets;
        });

        checkpoint = IntentCompat.getSerializableExtra(getIntent(), EXTRA_CHECKPOINT, Checkpoint.class);
        if (checkpoint == null || checkpoint.getTipoDesafio() == null) {
            finish();   // sem dados não há desafio
            return;
        }

        setResult(RESULT_CANCELED);
        sensorHelper = new SensorChallengeHelper(this);
        binding.txtTitulo.setText(checkpoint.getNome());
        binding.txtInstrucao.setText(checkpoint.getInstrucao());
        binding.btnCancelar.setOnClickListener(v -> finish());
        mostrarPainelDoDesafio();
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (checkpoint == null || concluido.get()) return;

        // Garante a permissão do sensor exigido por este desafio
        String permissao = permissaoNecessaria();
        if (permissao != null && !temPermissao(permissao)) {
            if (!permissaoNegada) pedirPermissao.launch(permissao);
            return;
        }

        switch (checkpoint.getTipoDesafio()) {
            case QR_CODE:
                if (!cameraIniciada) iniciarCamera();   // o CameraX acompanha o lifecycle sozinho
                break;
            case GIROSCOPIO:
                iniciarBussola();
                break;
            case MICROFONE:
                iniciarMicrofone();
                break;
        }
    }

    @Override
    protected void onPause() {
        if (sensorHelper != null) sensorHelper.pararTudo();   // solta sensores e microfone
        super.onPause();
    }

    @Override
    protected void onDestroy() {
        if (cameraExecutor != null) cameraExecutor.shutdown();
        if (leitorQr != null) leitorQr.close();
        super.onDestroy();
    }

    // ------------------------------------------------------------------------- Setup

    private void mostrarPainelDoDesafio() {
        Checkpoint.TipoDesafio tipo = checkpoint.getTipoDesafio();
        binding.painelQr.setVisibility(tipo == Checkpoint.TipoDesafio.QR_CODE ? View.VISIBLE : View.GONE);
        binding.painelBussola.setVisibility(tipo == Checkpoint.TipoDesafio.GIROSCOPIO ? View.VISIBLE : View.GONE);
        binding.painelMicrofone.setVisibility(tipo == Checkpoint.TipoDesafio.MICROFONE ? View.VISIBLE : View.GONE);

        switch (tipo) {
            case QR_CODE:    binding.txtStatus.setText(R.string.qr_aponte); break;
            case GIROSCOPIO: binding.txtStatus.setText(R.string.bussola_gire); break;
            case MICROFONE:  binding.txtStatus.setText(R.string.mic_instrucao); break;
        }
    }

    private String permissaoNecessaria() {
        switch (checkpoint.getTipoDesafio()) {
            case QR_CODE:   return Manifest.permission.CAMERA;
            case MICROFONE: return Manifest.permission.RECORD_AUDIO;
            default:        return null;   // giroscópio não exige permissão
        }
    }

    private boolean temPermissao(String permissao) {
        return ContextCompat.checkSelfPermission(this, permissao) == PackageManager.PERMISSION_GRANTED;
    }

    // --------------------------------------------------------- Desafio 1: QR Code

    private void iniciarCamera() {
        cameraIniciada = true;
        cameraExecutor = Executors.newSingleThreadExecutor();
        leitorQr = BarcodeScanning.getClient(new BarcodeScannerOptions.Builder()
                .setBarcodeFormats(Barcode.FORMAT_QR_CODE)
                .build());

        ListenableFuture<ProcessCameraProvider> futuro = ProcessCameraProvider.getInstance(this);
        futuro.addListener(() -> {
            try {
                ProcessCameraProvider provedor = futuro.get();

                Preview preview = new Preview.Builder().build();
                preview.setSurfaceProvider(binding.previewView.getSurfaceProvider());

                ImageAnalysis analise = new ImageAnalysis.Builder()
                        .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                        .build();
                analise.setAnalyzer(cameraExecutor, this::analisarQuadro);

                provedor.unbindAll();
                // bindToLifecycle: a câmera abre/fecha junto com a Activity (sem vazamento)
                provedor.bindToLifecycle(this, CameraSelector.DEFAULT_BACK_CAMERA, preview, analise);
            } catch (ExecutionException | InterruptedException | IllegalArgumentException
                     | IllegalStateException e) {
                Log.e(TAG, "Falha ao iniciar a câmera", e);
                binding.txtStatus.setText(R.string.erro_camera);
            }
        }, ContextCompat.getMainExecutor(this));
    }

    /** Roda na thread da câmera: envia cada quadro ao ML Kit e confere o conteúdo do QR. */
    @OptIn(markerClass = ExperimentalGetImage.class)
    private void analisarQuadro(@NonNull ImageProxy imagemProxy) {
        Image imagem = imagemProxy.getImage();
        if (imagem == null || concluido.get()) {
            imagemProxy.close();
            return;
        }
        InputImage entrada = InputImage.fromMediaImage(
                imagem, imagemProxy.getImageInfo().getRotationDegrees());

        leitorQr.process(entrada)
                .addOnSuccessListener(codigos -> {   // callbacks na thread principal
                    for (Barcode codigo : codigos) {
                        String valor = codigo.getRawValue();
                        if (valor != null && valor.trim().equals(checkpoint.getQrEsperado())) {
                            concluirDesafio();
                            return;
                        }
                    }
                    if (!codigos.isEmpty()) binding.txtStatus.setText(R.string.qr_incorreto);
                })
                .addOnFailureListener(e -> Log.w(TAG, "Falha ao ler QR Code", e))
                .addOnCompleteListener(tarefa -> imagemProxy.close());   // sempre libera o quadro
    }

    // ----------------------------------------------------- Desafio 2: Bússola Mágica

    private void iniciarBussola() {
        sensorHelper.iniciarBussola(checkpoint.getAzimuteAlvo(), new SensorChallengeHelper.BussolaListener() {
            @Override
            public void onAzimuteAtualizado(float azimuteAtual, float diferenca, boolean alinhado) {
                // A seta aponta para o alvo: quando o aparelho está alinhado, ela aponta para cima
                binding.txtSeta.setRotation(-diferenca);
                binding.txtSeta.setTextColor(alinhado ? 0xFF4CAF50 : 0xFFFF9800);
                binding.txtAzimute.setText(getString(R.string.bussola_azimute,
                        Math.round(azimuteAtual), Math.round(checkpoint.getAzimuteAlvo())));
                binding.txtStatus.setText(alinhado ? R.string.bussola_alinhado : R.string.bussola_gire);
            }

            @Override
            public void onTesouroAlinhado() {
                concluirDesafio();
            }

            @Override
            public void onErro(@NonNull String mensagem) {
                binding.txtStatus.setText(mensagem);
            }
        });
    }

    // ------------------------------------------------------ Desafio 3: Selo Sonoro

    private void iniciarMicrofone() {
        final double limite = checkpoint.getLimiteDecibeis();
        sensorHelper.iniciarMicrofone(limite, new SensorChallengeHelper.MicrofoneListener() {
            @Override
            public void onNivelSom(double decibeis) {
                int progresso = (int) Math.min(100, Math.max(0, decibeis / limite * 100));
                binding.barraSom.setProgress(progresso);
                binding.txtDb.setText(getString(R.string.mic_nivel,
                        Math.round(decibeis), Math.round(limite)));
            }

            @Override
            public void onSeloQuebrado() {
                binding.barraSom.setProgress(100);
                concluirDesafio();
            }

            @Override
            public void onErro(@NonNull String mensagem) {
                binding.txtStatus.setText(mensagem);
            }
        });
    }

    // --------------------------------------------------------------------- Conclusão

    private void concluirDesafio() {
        if (!concluido.compareAndSet(false, true)) return;   // garante que conclui uma única vez
        sensorHelper.pararTudo();
        binding.txtStatus.setText(R.string.desafio_sucesso);
        setResult(RESULT_OK);
        binding.getRoot().postDelayed(this::finish, 800);    // pausa curta para o jogador ver o sucesso
    }
}
