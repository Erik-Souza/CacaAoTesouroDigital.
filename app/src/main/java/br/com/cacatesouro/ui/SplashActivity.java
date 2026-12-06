package br.com.cacatesouro.ui;

import android.Manifest;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Bundle;
import android.provider.Settings;
import android.view.View;

import androidx.activity.EdgeToEdge;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;

import br.com.cacatesouro.R;
import br.com.cacatesouro.databinding.ActivitySplashBinding;

/**
 * Splash + solicitação de permissões em tempo de execução.
 * Somente a LOCALIZAÇÃO é obrigatória para entrar no mapa; câmera e microfone são
 * pedidos aqui por conveniência, mas a DesafioActivity pede de novo se faltarem.
 * (INTERNET e ACCESS_NETWORK_STATE são permissões "normais": não exigem solicitação.)
 */
public class SplashActivity extends AppCompatActivity {

    private static final String[] PERMISSOES = {
            Manifest.permission.ACCESS_FINE_LOCATION,
            Manifest.permission.ACCESS_COARSE_LOCATION,   // Android 12+ exige pedir as duas juntas
            Manifest.permission.CAMERA,
            Manifest.permission.RECORD_AUDIO
    };

    private ActivitySplashBinding binding;
    private boolean navegou = false;

    private final ActivityResultLauncher<String[]> pedirPermissoes = registerForActivityResult(
            new ActivityResultContracts.RequestMultiplePermissions(),
            resultado -> {
                if (temLocalizacao()) irParaMapa();
                else mostrarPermissaoNegada();
            });

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        EdgeToEdge.enable(this);
        binding = ActivitySplashBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());

        ViewCompat.setOnApplyWindowInsetsListener(binding.getRoot(), (view, insets) -> {
            Insets barras = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            view.setPadding(barras.left, barras.top, barras.right, barras.bottom);
            return insets;
        });

        binding.btnPermissoes.setOnClickListener(v -> aoClicarBotao());

        if (savedInstanceState == null && !temLocalizacao()) {
            pedirPermissoes.launch(PERMISSOES);
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        // Também cobre a volta das configurações do sistema com a permissão já concedida
        if (temLocalizacao()) irParaMapa();
    }

    private void aoClicarBotao() {
        boolean podePedirDeNovo = ActivityCompat.shouldShowRequestPermissionRationale(
                this, Manifest.permission.ACCESS_FINE_LOCATION);
        if (podePedirDeNovo) {
            pedirPermissoes.launch(PERMISSOES);
        } else {
            // "Não perguntar novamente": só é possível conceder nas configurações do app
            startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    Uri.fromParts("package", getPackageName(), null)));
        }
    }

    private void mostrarPermissaoNegada() {
        binding.txtStatus.setText(R.string.permissao_negada);
        boolean podePedirDeNovo = ActivityCompat.shouldShowRequestPermissionRationale(
                this, Manifest.permission.ACCESS_FINE_LOCATION);
        binding.btnPermissoes.setText(podePedirDeNovo ? R.string.btn_conceder : R.string.btn_abrir_config);
        binding.btnPermissoes.setVisibility(View.VISIBLE);
    }

    private boolean temLocalizacao() {
        return ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION)
                == PackageManager.PERMISSION_GRANTED;
    }

    private void irParaMapa() {
        if (navegou) return;
        navegou = true;
        startActivity(new Intent(this, MapActivity.class));
        finish();
    }
}
