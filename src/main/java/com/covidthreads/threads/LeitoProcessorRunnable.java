package com.covidthreads.threads;

import com.covidthreads.config.AppConfig;
import com.covidthreads.model.LeitoRecord;

import java.io.*;
import java.util.*;
import java.util.stream.Collectors;

/**
 * T4 — implements Runnable
 *
 * IO-bound 1: Lê leitos_filtrados.json do disco (gerado pela T2)
 * IO-bound 2: Grava estatisticas_leitos.json
 * IO-bound 3: Grava leitos_por_ano.json
 *
 * CPU-bound 1: Agrupa e calcula média de ocupação UTI por ano
 * CPU-bound 2: Agrupa e calcula média de ocupação CLI por ano
 * CPU-bound 3: Detecta pico de ocupação UTI por estado
 */
public class LeitoProcessorRunnable implements Runnable {

    private final List<LeitoRecord> leitos;
    private final String[]          statsCompartilhadas;

    public LeitoProcessorRunnable(List<LeitoRecord> leitos, String[] statsCompartilhadas) {
        this.leitos              = leitos;
        this.statsCompartilhadas = statsCompartilhadas;
    }

    @Override
    public void run() {
        String nome = Thread.currentThread().getName();
        System.out.println("[" + nome + "] Iniciando processamento de leitos...");
        long inicio = System.currentTimeMillis();

        try {
            // ── IO-BOUND 1: lê leitos_filtrados.json ─────────────────────────
            System.out.println("[" + nome + "] IO-1: Lendo leitos_filtrados.json...");
            StringBuilder sb = new StringBuilder();
            try (BufferedReader br = new BufferedReader(new FileReader(AppConfig.LEITOS_JSON_PATH))) {
                String linha;
                while ((linha = br.readLine()) != null) sb.append(linha).append("\n");
            }
            // confirma tamanho lido
            System.out.println("[" + nome + "] IO-1: " + leitos.size() + " registros em memória");

            // ── CPU-BOUND 1: média UTI por ano ────────────────────────────────
            System.out.println("[" + nome + "] CPU-1: Calculando média UTI por ano...");
            Map<String, Double> mediaUtiAno = leitos.stream()
                .filter(l -> l.ocupacaoUti > 0 && l.dataNotificacao.length() >= 4)
                .collect(Collectors.groupingBy(
                    l -> l.dataNotificacao.substring(0, 4),
                    Collectors.averagingDouble(l -> l.ocupacaoUti)
                ));

            // ── CPU-BOUND 2: média CLI por ano ────────────────────────────────
            System.out.println("[" + nome + "] CPU-2: Calculando média CLI por ano...");
            Map<String, Double> mediaCliAno = leitos.stream()
                .filter(l -> l.ocupacaoCli > 0 && l.dataNotificacao.length() >= 4)
                .collect(Collectors.groupingBy(
                    l -> l.dataNotificacao.substring(0, 4),
                    Collectors.averagingDouble(l -> l.ocupacaoCli)
                ));

            // ── CPU-BOUND 3: pico de UTI por estado ───────────────────────────
            System.out.println("[" + nome + "] CPU-3: Detectando pico UTI por estado...");
            Map<String, Double> picoUtiEstado = leitos.stream()
                .filter(l -> l.ocupacaoUti > 0)
                .collect(Collectors.groupingBy(
                    l -> l.estado,
                    Collectors.collectingAndThen(
                        Collectors.maxBy(Comparator.comparingDouble(l -> l.ocupacaoUti)),
                        opt -> opt.map(l -> l.ocupacaoUti).orElse(0.0)
                    )
                ));

            double mediaUtiGeral = leitos.stream().filter(l -> l.ocupacaoUti > 0)
                .mapToDouble(l -> l.ocupacaoUti).average().orElse(0);
            double mediaCliGeral = leitos.stream().filter(l -> l.ocupacaoCli > 0)
                .mapToDouble(l -> l.ocupacaoCli).average().orElse(0);
            double totalObitos   = leitos.stream().mapToDouble(l -> l.saidaObitos).sum();

            // ── IO-BOUND 2: grava estatisticas_leitos.json ────────────────────
            System.out.println("[" + nome + "] IO-2: Gravando estatisticas_leitos.json...");
            String statsJson = String.format(
                "{\"mediaUtiGeral\":%.2f,\"mediaCliGeral\":%.2f,\"totalObitos\":%.0f,\"registros\":%d}",
                mediaUtiGeral, mediaCliGeral, totalObitos, leitos.size()
            );
            try (BufferedWriter bw = new BufferedWriter(new FileWriter(AppConfig.LEITOS_STATS_PATH))) {
                bw.write(statsJson);
            }

            synchronized (statsCompartilhadas) {
                statsCompartilhadas[0] = statsJson;
            }

            // ── IO-BOUND 3: grava leitos_por_ano.json ─────────────────────────
            System.out.println("[" + nome + "] IO-3: Gravando leitos_por_ano.json...");
            try (BufferedWriter bw = new BufferedWriter(new FileWriter(AppConfig.LEITOS_ANO_PATH))) {
                bw.write("{\n");
                Set<String> anos = new TreeSet<>(mediaUtiAno.keySet());
                anos.addAll(mediaCliAno.keySet());
                boolean primeiro = true;
                for (String ano : anos) {
                    if (!primeiro) bw.write(",\n");
                    bw.write(String.format("  \"%s\":{\"mediaUti\":%.2f,\"mediaCli\":%.2f,\"picoMaxUti\":%.2f}",
                        ano,
                        mediaUtiAno.getOrDefault(ano, 0.0),
                        mediaCliAno.getOrDefault(ano, 0.0),
                        picoUtiEstado.values().stream().mapToDouble(Double::doubleValue).max().orElse(0)
                    ));
                    primeiro = false;
                }
                bw.write("\n}");
            }

            long fim = System.currentTimeMillis();
            System.out.println("[" + nome + "] Concluído em " + (fim - inicio) + "ms");

        } catch (Exception e) {
            System.err.println("[" + nome + "] ERRO: " + e.getMessage());
            e.printStackTrace();
        }
    }
}
