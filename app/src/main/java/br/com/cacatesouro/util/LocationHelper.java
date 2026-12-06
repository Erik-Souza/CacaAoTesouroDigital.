package br.com.cacatesouro.util;

import android.Manifest;
import android.annotation.SuppressLint;
import android.content.Context;
import android.content.pm.PackageManager;
import android.location.Location;
import android.os.Looper;

import androidx.annotation.NonNull;
import androidx.core.content.ContextCompat;

import com.google.android.gms.location.FusedLocationProviderClient;
import com.google.android.gms.location.LocationAvailability;
import com.google.android.gms.location.LocationCallback;
import com.google.android.gms.location.LocationRequest;
import com.google.android.gms.location.LocationResult;
import com.google.android.gms.location.LocationServices;
import com.google.android.gms.location.Priority;

import br.com.cacatesouro.R;

/**
 * Encapsula o FusedLocationProviderClient: rastreamento do GPS em tempo real
 * e cálculo de distância.
 *
 * Ciclo de vida: chame {@link #iniciar()} no onResume() e {@link #parar()} no onPause()
 * da Activity. Assim o GPS não fica ligado em segundo plano (economia de bateria)
 * e o callback não mantém referência à Activity (sem vazamento de memória).
 */
public class LocationHelper {

    /** Callback entregue sempre na thread principal. */
    public interface Listener {
        void onNovaLocalizacao(@NonNull Location localizacao);
        void onErroLocalizacao(@NonNull String mensagem);
    }

    private final Context context;
    private final FusedLocationProviderClient cliente;
    private final LocationRequest requisicao;
    private final Listener listener;

    private boolean ativo = false;
    private boolean semSinal = false;   // evita repetir o aviso de "GPS indisponível"

    private final LocationCallback callback = new LocationCallback() {
        @Override
        public void onLocationResult(@NonNull LocationResult resultado) {
            Location local = resultado.getLastLocation();
            if (local != null) {
                semSinal = false;
                listener.onNovaLocalizacao(local);
            }
        }

        @Override
        public void onLocationAvailability(@NonNull LocationAvailability disponibilidade) {
            if (!disponibilidade.isLocationAvailable() && !semSinal) {
                semSinal = true;
                listener.onErroLocalizacao(context.getString(R.string.erro_gps_indisponivel));
            }
        }
    };

    public LocationHelper(Context context, Listener listener) {
        this.context = context.getApplicationContext();
        this.listener = listener;
        this.cliente = LocationServices.getFusedLocationProviderClient(this.context);

        // Alta precisão, atualização a cada 2 s (no mínimo 1 s) e só se o jogador
        // se mover pelo menos 1 m: equilíbrio entre precisão e bateria.
        this.requisicao = new LocationRequest.Builder(Priority.PRIORITY_HIGH_ACCURACY, 2000L)
                .setMinUpdateIntervalMillis(1000L)
                .setMinUpdateDistanceMeters(1f)
                .build();
    }

    public boolean temPermissao() {
        return ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION)
                == PackageManager.PERMISSION_GRANTED;
    }

    /** Começa a receber atualizações de posição. Seguro chamar mais de uma vez. */
    @SuppressLint("MissingPermission") // a permissão é verificada logo abaixo
    public void iniciar() {
        if (ativo) return;
        if (!temPermissao()) {
            listener.onErroLocalizacao(context.getString(R.string.erro_sem_permissao_localizacao));
            return;
        }
        try {
            // Posição em cache: dá uma primeira resposta rápida antes do primeiro fix do GPS
            cliente.getLastLocation().addOnSuccessListener(local -> {
                if (ativo && local != null) listener.onNovaLocalizacao(local);
            });
            cliente.requestLocationUpdates(requisicao, callback, Looper.getMainLooper());
            ativo = true;
        } catch (SecurityException e) {
            listener.onErroLocalizacao(context.getString(R.string.erro_localizacao));
        }
    }

    /** Para as atualizações (chamar no onPause). */
    public void parar() {
        if (!ativo) return;
        cliente.removeLocationUpdates(callback);
        ativo = false;
    }

    /** Distância em metros entre dois pontos (geodésica, via Location.distanceBetween). */
    public static float distanciaEmMetros(double lat1, double lon1, double lat2, double lon2) {
        float[] resultado = new float[1];
        Location.distanceBetween(lat1, lon1, lat2, lon2, resultado);
        return resultado[0];
    }
}
