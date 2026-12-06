package br.com.cacatesouro.model;

/** Estado do jogador: pontuação acumulada e em qual checkpoint ele está. */
public class Jogador {

    private final String nome;
    private int pontuacao;
    private int indiceCheckpointAtual;

    public Jogador(String nome) {
        this.nome = nome;
    }

    /** Soma os pontos do desafio concluído e avança para o próximo checkpoint. */
    public void registrarConclusao(int pontosGanhos) {
        this.pontuacao += pontosGanhos;
        this.indiceCheckpointAtual++;
    }

    public String getNome() { return nome; }
    public int getPontuacao() { return pontuacao; }
    public int getIndiceCheckpointAtual() { return indiceCheckpointAtual; }
}
