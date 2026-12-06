package br.com.cacatesouro.ui;

import android.Manifest;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.location.Location;
import android.os.Bundle;
import android.widget.FrameLayout;

import androidx.activity.EdgeToEdge;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.lifecycle.ViewModelProvider;

import com.google.android.gms.maps.CameraUpdateFactory;
import com.google.android.gms.maps.GoogleMap;
import com.google.android.gms.maps.OnMapReadyCallback;
import com.google.android.gms.maps.SupportMapFragment;
import com.google.android.gms.maps.model.BitmapDescriptorFactory;
import com.google.android.gms.maps.model.CircleOptions;
import com.google.android.gms.maps.model.LatLng;
import com.google.android.gms.maps.model.LatLngBounds;
import com.google.android.gms.maps.model.MarkerOptions;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.snackbar.Snackbar;

import java.util.List;

import br.com.cacatesouro.R;
import br.com.cacatesouro.databinding.ActivityMapBinding;
import br.com.cacatesouro.model.Checkpoint;
import br.com.cacatesouro.util.LocationHelper;
import br.com.cacatesouro.viewmodel.MapViewModel;

/**
 * Tela principal: mapa, posição do jogador, geofences dos checkpoints e botão de desafio.
 * A Activity só cuida da UI; o estado e as regras ficam no {@link MapViewModel}.
 */
public class MapActivity extends AppCompatActivity implements OnMapReadyCallback, LocationHelper.Listener {

    // Cores dos círculos de geofence (ARGB)
    private static final int COR_ALVO_BORDA = 0xFFFF9800;
    private static final int COR_ALVO_FUNDO = 0x33FF9800;
    private static final int COR_OK_BORDA = 0xFF4CAF50;
    private static final int COR_OK_FUNDO = 0x334CAF50;

    private ActivityMapBinding binding;
    private MapViewModel viewModel;
    private GoogleMap mapa;
    private LocationHelper locationHelper;

    private LatLng ultimaPosicao;
    private boolean cameraEnquadrada = false;

    /** Abre a DesafioActivity e recebe o resultado (RESULT_OK = desafio vencido). */
    private final ActivityResultLauncher<Intent> desafioLauncher = registerForActivityResult(
            new ActivityResultContracts.StartActivityForResult(),
            resultado -> {
                if (resultado.getResultCode() == RESULT_OK) aoConcluirDesafio();
            });

    // ------------------------------------------------------------------ Ciclo de vida

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        EdgeToEdge.enable(this);
        binding = ActivityMapBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());
        ajustarInsets();

        viewModel = new ViewModelProvider(this).get(MapViewModel.class);
        locationHelper = new LocationHelper(this, this);

        observarViewModel();
        binding.btnDesafio.setOnClickListener(v -> abrirDesafio());

        SupportMapFragment fragmento = (SupportMapFragment)
                getSupportFragmentManager().findFragmentById(R.id.mapa);
        if (fragmento != null) fragmento.getMapAsync(this);
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (!temPermissaoLocalizacao()) {
            // O usuário revogou a permissão nas configurações: volta para a Splash
            startActivity(new Intent(this, SplashActivity.class));
            finish();
            return;
        }
        habilitarCamadaLocalizacao();
        locationHelper.iniciar();   // liga o GPS
    }

    @Override
    protected void onPause() {
        locationHelper.parar();     // desliga o GPS: economiza bateria e solta o callback
        super.onPause();
    }

    @Override
    protected void onDestroy() {
        mapa = null;
        binding = null;
        super.onDestroy();
    }

    // -------------------------------------------------------------------- Observadores

    private void observarViewModel() {
        viewModel.getCheckpoints().observe(this, lista -> {
            atualizarMapa();
            atualizarTextoPista();
            viewModel.recalcular();
            tentarEnquadrarCamera();
        });

        viewModel.getIndiceAtual().observe(this, indice -> {
            atualizarMapa();
            atualizarTextoPista();
            tentarEnquadrarCamera();
        });

        viewModel.getPontuacao().observe(this, pontos ->
                binding.txtPontuacao.setText(getString(R.string.pontuacao_formato, pontos)));

        viewModel.getDistancia().observe(this, metros ->
                binding.txtDistancia.setText(formatarDistancia(metros)));

        // O botão só fica habilitado quando o jogador entra no raio do checkpoint
        viewModel.getDentroDoRaio().observe(this, dentro ->
                binding.btnDesafio.setEnabled(Boolean.TRUE.equals(dentro)));

        viewModel.getErro().observe(this, mensagem -> {
            if (mensagem != null) {
                Snackbar.make(binding.getRoot(), mensagem, Snackbar.LENGTH_LONG).show();
                viewModel.erroExibido();
            }
        });
    }

    private String formatarDistancia(Float metros) {
        if (metros == null) {
            return getString(viewModel.isJogoConcluido()
                    ? R.string.distancia_nenhuma : R.string.distancia_calculando);
        }
        if (metros < 1000f) return getString(R.string.distancia_metros, Math.round(metros));
        return getString(R.string.distancia_km, metros / 1000f);
    }

    /** A pista exibida é a revelada pelo último desafio concluído. */
    private void atualizarTextoPista() {
        List<Checkpoint> lista = viewModel.getCheckpoints().getValue();
        Integer indice = viewModel.getIndiceAtual().getValue();
        if (lista == null || indice == null) return;

        if (viewModel.isJogoConcluido()) {
            binding.txtPista.setText(R.string.jogo_concluido);
        } else if (indice == 0) {
            binding.txtPista.setText(R.string.pista_inicial);
        } else {
            binding.txtPista.setText(lista.get(indice - 1).getPista());
        }
    }

    // ------------------------------------------------------------------------- Mapa

    @Override
    public void onMapReady(@NonNull GoogleMap googleMap) {
        mapa = googleMap;
        mapa.getUiSettings().setCompassEnabled(true);
        mapa.getUiSettings().setMapToolbarEnabled(false);
        mapa.setMaxZoomPreference(19f);
        habilitarCamadaLocalizacao();
        atualizarMapa();
        tentarEnquadrarCamera();
    }

    /** Mostra o ponto azul da posição atual do jogador em tempo real. */
    private void habilitarCamadaLocalizacao() {
        if (mapa == null || !temPermissaoLocalizacao()) return;
        try {
            mapa.setMyLocationEnabled(true);
        } catch (SecurityException e) {
            // Permissão revogada entre a checagem e a chamada: o onResume trata na próxima volta
        }
    }

    /**
     * Redesenha marcadores e círculos de geofence. Checkpoints futuros ficam ocultos
     * (mistério da caçada); o atual aparece em laranja e os concluídos em verde.
     */
    private void atualizarMapa() {
        List<Checkpoint> lista = viewModel.getCheckpoints().getValue();
        Integer indice = viewModel.getIndiceAtual().getValue();
        if (mapa == null || lista == null || indice == null) return;

        mapa.clear();
        for (int i = 0; i < lista.size() && i <= indice; i++) {
            Checkpoint cp = lista.get(i);
            boolean concluido = i < indice;
            LatLng posicao = new LatLng(cp.getLatitude(), cp.getLongitude());

            mapa.addMarker(new MarkerOptions()
                    .position(posicao)
                    .title(cp.getNome())
                    .icon(BitmapDescriptorFactory.defaultMarker(
                            concluido ? BitmapDescriptorFactory.HUE_GREEN
                                      : BitmapDescriptorFactory.HUE_ORANGE)));

            mapa.addCircle(new CircleOptions()
                    .center(posicao)
                    .radius(cp.getRaioMetros())          // raio do geofence em metros
                    .strokeWidth(4f)
                    .strokeColor(concluido ? COR_OK_BORDA : COR_ALVO_BORDA)
                    .fillColor(concluido ? COR_OK_FUNDO : COR_ALVO_FUNDO));
        }
    }

    /** Enquadra jogador + alvo na tela, uma vez, quando ambos já são conhecidos. */
    private void tentarEnquadrarCamera() {
        if (cameraEnquadrada || mapa == null || ultimaPosicao == null) return;
        Checkpoint alvo = viewModel.getCheckpointAtual();
        if (alvo == null) return;

        LatLng posicaoAlvo = new LatLng(alvo.getLatitude(), alvo.getLongitude());
        try {
            LatLngBounds limites = new LatLngBounds.Builder()
                    .include(ultimaPosicao).include(posicaoAlvo).build();
            mapa.animateCamera(CameraUpdateFactory.newLatLngBounds(limites, 200));
        } catch (IllegalStateException e) {
            // O mapa ainda não terminou o layout: centraliza no alvo como alternativa
            mapa.animateCamera(CameraUpdateFactory.newLatLngZoom(posicaoAlvo, 17f));
        }
        cameraEnquadrada = true;
    }

    // ------------------------------------------------------- Localização (GPS)

    @Override
    public void onNovaLocalizacao(@NonNull Location localizacao) {
        ultimaPosicao = new LatLng(localizacao.getLatitude(), localizacao.getLongitude());
        viewModel.atualizarLocalizacao(localizacao);   // recalcula distância e proximidade
        tentarEnquadrarCamera();
    }

    @Override
    public void onErroLocalizacao(@NonNull String mensagem) {
        if (binding != null) Snackbar.make(binding.getRoot(), mensagem, Snackbar.LENGTH_LONG).show();
    }

    private boolean temPermissaoLocalizacao() {
        return ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION)
                == PackageManager.PERMISSION_GRANTED;
    }

    // ----------------------------------------------------------------- Desafios

    private void abrirDesafio() {
        Checkpoint alvo = viewModel.getCheckpointAtual();
        if (alvo == null) return;
        Intent intent = new Intent(this, DesafioActivity.class);
        intent.putExtra(DesafioActivity.EXTRA_CHECKPOINT, alvo);
        desafioLauncher.launch(intent);
    }

    /** Desafio vencido: soma pontos, mostra a pista (ou a vitória) e avança o alvo no mapa. */
    private void aoConcluirDesafio() {
        Checkpoint concluido = viewModel.getCheckpointAtual();
        if (concluido == null) return;

        cameraEnquadrada = false;            // reenquadra a câmera no novo alvo
        viewModel.concluirDesafio();         // atualiza pontos, índice e mapa via LiveData

        boolean fim = viewModel.isJogoConcluido();
        String mensagem = getString(R.string.pista_mensagem, concluido.getPontos(), concluido.getPista());
        if (fim) {
            mensagem += "\n\n" + getString(R.string.vitoria_mensagem, viewModel.getPontuacaoAtual());
            // Próxima etapa: enviar a pontuação final ao ranking global (Retrofit)
        }

        new MaterialAlertDialogBuilder(this)
                .setTitle(fim ? R.string.vitoria_titulo : R.string.pista_titulo)
                .setMessage(mensagem)
                .setCancelable(false)
                .setPositiveButton(android.R.string.ok, null)
                .show();
    }

    // ------------------------------------------------------------------- Insets

    /** Evita que os cartões fiquem sob a barra de status/navegação (edge-to-edge). */
    private void ajustarInsets() {
        final int margem = (int) (12 * getResources().getDisplayMetrics().density);
        ViewCompat.setOnApplyWindowInsetsListener(binding.getRoot(), (view, insets) -> {
            Insets barras = insets.getInsets(WindowInsetsCompat.Type.systemBars());

            FrameLayout.LayoutParams topo = (FrameLayout.LayoutParams) binding.cartaoTopo.getLayoutParams();
            topo.topMargin = margem + barras.top;
            binding.cartaoTopo.setLayoutParams(topo);

            FrameLayout.LayoutParams base = (FrameLayout.LayoutParams) binding.cartaoBase.getLayoutParams();
            base.bottomMargin = margem + barras.bottom;
            binding.cartaoBase.setLayoutParams(base);
            return insets;
        });
    }
}
