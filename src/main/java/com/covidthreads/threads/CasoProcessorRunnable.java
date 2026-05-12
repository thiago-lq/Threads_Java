package com.covidthreads.threads;

import com.covidthreads.config.AppConfig;
import com.covidthreads.model.CasoRecord;
import com.covidthreads.util.CryptoUtil;

import java.io.*;
import java.util.*;
import java.util.stream.Collectors;

/**
 * T3 — implements Runnable
 *
 * IO-bound 1: Lê casos_filtrados.json do disco (gerado pela T1)
 * IO-bound 2: Grava casos_criptografados.json (MD5 + SHA-256 + AES)
 * IO-bound 3: Grava estatisticas_casos.json
 *
 * CPU-bound 1: Criptografa registros com AES
 * CPU-bound 2: Análise de frequência de estados
 * CPU-bound 3: Calcula e ordena taxa de mortalidade por estado
 */
public class CasoProcessorRunnable implements Runnable {

    private final List<CasoRecord> casos;

    public CasoProcessorRunnable(List<CasoRecord> casos) {
        this.casos = casos;
    }

    @Override
    public void run() {
        String nome = Thread.currentThread().getName();
        System.out.println("[" + nome + "] Iniciando processamento de casos...");
        long inicio = System.currentTimeMillis();

        try {
            // ── IO-BOUND 1: lê casos_filtrados.json ──────────────────────────
            System.out.println("[" + nome + "] IO-1: Lendo casos_filtrados.json...");
            StringBuilder sb = new StringBuilder();
            try (BufferedReader br = new BufferedReader(new FileReader(AppConfig.CASOS_JSON_PATH))) {
                String linha;
                while ((linha = br.readLine()) != null) sb.append(linha).append("\n");
            }
            String jsonConteudo = sb.toString();

            // ── CPU-BOUND 1: AES em cada registro ────────────────────────────
            System.out.println("[" + nome + "] CPU-1: Criptografando com AES...");
            List<String> aesLista = new ArrayList<>();
            for (CasoRecord r : casos)
                aesLista.add(CryptoUtil.aesEncrypt(r.toJson()));

            // ── IO-BOUND 2: grava casos_criptografados.json ───────────────────
            System.out.println("[" + nome + "] IO-2: Gravando casos_criptografados.json...");
            try (BufferedWriter bw = new BufferedWriter(new FileWriter(AppConfig.CASOS_CRIPTO_PATH))) {
                bw.write("[\n");
                for (int i = 0; i < casos.size(); i++) {
                    CasoRecord r = casos.get(i);
                    bw.write(String.format(
                        "  {\"state\":\"%s\",\"confirmed\":%d,\"deaths\":%d,\"aes\":\"%s\"}",
                        r.state, r.confirmed, r.deaths, aesLista.get(i)
                    ));
                    if (i < casos.size() - 1) bw.write(",");
                    bw.newLine();
                }
                bw.write("]");
            }

            // ── CPU-BOUND 2: frequência de estados ───────────────────────────
            System.out.println("[" + nome + "] CPU-2: Calculando frequência de estados...");
            Map<String, Long> freq = casos.stream()
                .collect(Collectors.groupingBy(r -> r.state, Collectors.counting()));

            // ── CPU-BOUND 3: ranking por taxa de mortalidade ──────────────────
            System.out.println("[" + nome + "] CPU-3: Calculando ranking de mortalidade...");
            List<CasoRecord> rankMortalidade = casos.stream()
                .sorted((a, b) -> Double.compare(b.deathRate, a.deathRate))
                .collect(Collectors.toList());

            int totalConfirmados = casos.stream().mapToInt(r -> r.confirmed).sum();
            int totalMortes      = casos.stream().mapToInt(r -> r.deaths).sum();
            double mediaMortalidade = casos.stream().mapToDouble(r -> r.deathRate).average().orElse(0);

            // ── IO-BOUND 3: grava estatisticas_casos.json ────────────────────
            System.out.println("[" + nome + "] IO-3: Gravando estatisticas_casos.json...");
            try (BufferedWriter bw = new BufferedWriter(new FileWriter(AppConfig.CASOS_STATS_PATH))) {
                bw.write("{\n");
                bw.write(String.format("  \"totalConfirmados\":%d,\n", totalConfirmados));
                bw.write(String.format("  \"totalMortes\":%d,\n", totalMortes));
                bw.write(String.format("  \"mediaMortalidade\":%.4f,\n", mediaMortalidade));
                bw.write("  \"rankMortalidade\":[\n");
                for (int i = 0; i < rankMortalidade.size(); i++) {
                    CasoRecord r = rankMortalidade.get(i);
                    bw.write(String.format("    {\"state\":\"%s\",\"deathRate\":%.4f}", r.state, r.deathRate));
                    if (i < rankMortalidade.size() - 1) bw.write(",");
                    bw.newLine();
                }
                bw.write("  ]\n}");
            }

            long fim = System.currentTimeMillis();
            System.out.println("[" + nome + "] Concluído em " + (fim - inicio) + "ms");

        } catch (Exception e) {
            System.err.println("[" + nome + "] ERRO: " + e.getMessage());
            e.printStackTrace();
        }
    }
}
