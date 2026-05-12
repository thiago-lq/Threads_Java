package com.covidthreads.model;

public class LeitoRecord {
    public String dataNotificacao;
    public String estado;
    public String municipio;
    public double ocupacaoUti;
    public double ocupacaoCli;
    public double saidaObitos;
    public double saidaAltas;

    public LeitoRecord(String dataNotificacao, String estado, String municipio,
                       double ocupacaoUti, double ocupacaoCli,
                       double saidaObitos, double saidaAltas) {
        this.dataNotificacao = dataNotificacao;
        this.estado          = estado;
        this.municipio       = municipio;
        this.ocupacaoUti     = ocupacaoUti;
        this.ocupacaoCli     = ocupacaoCli;
        this.saidaObitos     = saidaObitos;
        this.saidaAltas      = saidaAltas;
    }

    public String toJson() {
        return String.format(
            "{\"dataNotificacao\":\"%s\",\"estado\":\"%s\",\"municipio\":\"%s\"," +
            "\"ocupacaoUti\":%.2f,\"ocupacaoCli\":%.2f,\"saidaObitos\":%.2f,\"saidaAltas\":%.2f}",
            dataNotificacao, estado, municipio, ocupacaoUti, ocupacaoCli, saidaObitos, saidaAltas
        );
    }
}
