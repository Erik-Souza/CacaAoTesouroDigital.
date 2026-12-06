package br.com.cacatesouro.data;

import android.content.Context;

import com.google.gson.Gson;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import com.google.gson.reflect.TypeToken;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.lang.reflect.Type;
import java.nio.charset.StandardCharsets;
import java.util.List;

import br.com.cacatesouro.model.Checkpoint;

/**
 * Fonte de dados das rotas. Nesta versão lê o JSON local (assets/checkpoints.json),
 * que serve de "API simulada" e de fallback offline. A versão online (Retrofit)
 * deve devolver o mesmo formato de JSON.
 *
 * ATENÇÃO: métodos bloqueantes (I/O) - chame sempre fora da thread principal.
 */
public class CheckpointRepository {

    private static final String ARQUIVO_ROTA = "checkpoints.json";

    private final Context context;

    public CheckpointRepository(Context context) {
        this.context = context.getApplicationContext();   // evita vazar Activity
    }

    public List<Checkpoint> carregarRotaLocal() throws IOException, JsonParseException {
        try (InputStream is = context.getAssets().open(ARQUIVO_ROTA);
             InputStreamReader leitor = new InputStreamReader(is, StandardCharsets.UTF_8)) {

            JsonObject raiz = JsonParser.parseReader(leitor).getAsJsonObject();
            Type tipoLista = new TypeToken<List<Checkpoint>>() {}.getType();
            List<Checkpoint> lista = new Gson().fromJson(raiz.getAsJsonArray("checkpoints"), tipoLista);

            if (lista == null || lista.isEmpty()) {
                throw new JsonParseException("A rota não possui checkpoints.");
            }
            return lista;
        }
    }
}
