package br.com.cacatesouro.viewmodel;

import android.app.Application;
import android.location.Location;

import androidx.annotation.NonNull;
import androidx.lifecycle.AndroidViewModel;
import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;

import com.google.gson.JsonParseException;

import java.io.IOException;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import br.com.cacatesouro.R;
import br.com.cacatesouro.data.CheckpointRepository;
import br.com.cacatesouro.model.Checkpoint;
import br.com.cacatesouro.model.Jogador;
import br.com.cacatesouro.util.LocationHelper;

/**
 * ViewModel da tela do mapa (MVVM). Guarda o estado do jogo e a regra de proximidade,
 * sobrevive a rotações de tela e não conhece nenhuma View.
 *
 * Os métodos que usam setValue() devem ser chamados na thread principal.
 */
public class MapViewModel extends AndroidViewModel {

    private final CheckpointRepository repositorio;
    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private final Jogador jogador = new Jogador("Jogador 1");

    private final MutableLiveData<List<Checkpoint>> checkpoints = new MutableLiveData<>();
    private final MutableLiveData<Integer> pontuacao = new MutableLiveData<>(0);
    private final MutableLiveData<Integer> indiceAtual = new MutableLiveData<>(0);
    private final MutableLiveData<Float> distancia = new MutableLiveData<>();        // null = desconhecida
    private final MutableLiveData<Boolean> dentroDoRaio = new MutableLiveData<>(false);
    private final MutableLiveData<String> erro = new MutableLiveData<>();

    private Location ultimaLocalizacao;

    public MapViewModel(@NonNull Application application) {
        super(application);
        repositorio = new CheckpointRepository(application);
        carregarRota();
    }

    /** Carrega a rota em background (I/O fora da thread principal). */
    private void carregarRota() {
        executor.execute(() -> {
            try {
                checkpoints.postValue(repositorio.carregarRotaLocal());
            } catch (IOException | JsonParseException | IllegalStateException e) {
                erro.postValue(getApplication().getString(R.string.erro_carregar_rota));
            }
        });
    }

    // ------------------------------------------------------------- Regras do jogo

    /** Recebe uma nova posição do GPS e recalcula distância e proximidade. */
    public void atualizarLocalizacao(@NonNull Location localizacao) {
        ultimaLocalizacao = localizacao;
        recalcular();
    }

    /** Recalcula a distância até o objetivo atual e se o jogador está dentro do raio. */
    public void recalcular() {
        Checkpoint alvo = getCheckpointAtual();
        if (alvo == null || ultimaLocalizacao == null) {
            distancia.setValue(null);
            dentroDoRaio.setValue(false);
            return;
        }
        float metros = LocationHelper.distanciaEmMetros(
                ultimaLocalizacao.getLatitude(), ultimaLocalizacao.getLongitude(),
                alvo.getLatitude(), alvo.getLongitude());
        distancia.setValue(metros);
        dentroDoRaio.setValue(metros <= alvo.getRaioMetros());
    }

    /** Chamado quando o desafio do checkpoint atual foi vencido. */
    public void concluirDesafio() {
        Checkpoint atual = getCheckpointAtual();
        if (atual == null) return;
        jogador.registrarConclusao(atual.getPontos());
        pontuacao.setValue(jogador.getPontuacao());
        indiceAtual.setValue(jogador.getIndiceCheckpointAtual());
        recalcular();
    }

    /** Checkpoint-alvo atual, ou null se a rota ainda não carregou / o jogo terminou. */
    public Checkpoint getCheckpointAtual() {
        List<Checkpoint> lista = checkpoints.getValue();
        Integer indice = indiceAtual.getValue();
        if (lista == null || indice == null || indice >= lista.size()) return null;
        return lista.get(indice);
    }

    public boolean isJogoConcluido() {
        List<Checkpoint> lista = checkpoints.getValue();
        Integer indice = indiceAtual.getValue();
        return lista != null && indice != null && indice >= lista.size();
    }

    public int getPontuacaoAtual() {
        return jogador.getPontuacao();
    }

    /** Evita que o mesmo erro seja exibido de novo após rotação de tela. */
    public void erroExibido() {
        erro.setValue(null);
    }

    // --------------------------------------------------------- LiveData (somente leitura)

    public LiveData<List<Checkpoint>> getCheckpoints() { return checkpoints; }
    public LiveData<Integer> getPontuacao() { return pontuacao; }
    public LiveData<Integer> getIndiceAtual() { return indiceAtual; }
    public LiveData<Float> getDistancia() { return distancia; }
    public LiveData<Boolean> getDentroDoRaio() { return dentroDoRaio; }
    public LiveData<String> getErro() { return erro; }

    @Override
    protected void onCleared() {
        executor.shutdown();   // não deixa a thread de I/O vazar
    }
}
