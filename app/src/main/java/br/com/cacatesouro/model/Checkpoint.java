package br.com.cacatesouro.model;

import java.io.Serializable;

/**
 * Ponto geográfico (checkpoint) da caçada. Os campos têm o mesmo nome das chaves
 * do JSON, então o Gson faz o mapeamento automaticamente.
 * Serializable para poder ser enviado à DesafioActivity via Intent.
 */
public class Checkpoint implements Serializable {

    private static final long serialVersionUID = 1L;

    /** Sensor exigido para liberar este checkpoint. */
    public enum TipoDesafio {
        QR_CODE,     // Câmera + ML Kit
        GIROSCOPIO,  // Bússola mágica (vetor de rotação)
        MICROFONE    // Medidor de decibéis
    }

    private int id;
    private String nome;
    private double latitude;
    private double longitude;
    private double raioMetros = 20.0;          // raio do geofence (padrão: 20 m)
    private TipoDesafio tipoDesafio;
    private String instrucao;                  // o que o jogador deve fazer
    private String pista;                      // texto revelado ao concluir o desafio
    private int pontos;

    // Parâmetros específicos de cada tipo de desafio
    private String qrEsperado;                 // QR_CODE: conteúdo esperado
    private float azimuteAlvo;                 // GIROSCOPIO: direção do tesouro (0-360°, 0 = norte)
    private double limiteDecibeis = 75.0;      // MICROFONE: nível mínimo para quebrar o selo

    public int getId() { return id; }
    public String getNome() { return nome; }
    public double getLatitude() { return latitude; }
    public double getLongitude() { return longitude; }
    public double getRaioMetros() { return raioMetros; }
    public TipoDesafio getTipoDesafio() { return tipoDesafio; }
    public String getInstrucao() { return instrucao; }
    public String getPista() { return pista; }
    public int getPontos() { return pontos; }
    public String getQrEsperado() { return qrEsperado; }
    public float getAzimuteAlvo() { return azimuteAlvo; }
    public double getLimiteDecibeis() { return limiteDecibeis; }
}
