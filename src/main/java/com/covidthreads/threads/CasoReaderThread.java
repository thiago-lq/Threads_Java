package com.covidthreads.threads;

import com.covidthreads.config.AppConfig;
import com.covidthreads.model.CasoRecord;
import com.covidthreads.util.CryptoUtil;

import java.io.*;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.*;
import java.util.stream.Collectors;

/**
 * T1 — extends Thread
 *
 * IO-bound 1: Lê caso.csv e filtra os 27 estados (is_last=True, place_type=state)
 * IO-bound 2: Grava casos_filtrados.json
 * IO-bound 3: Grava log de execução (thread_t1.log)
 *
 * CPU-bound 1: Criptografa cada registro com MD5
 * CPU-bound 2: Criptografa cada registro com SHA-256
 * CPU-bound 3: Calcula ranking dos estados por confirmados (score normalizado)
 */
public class CasoReaderThread extends Thread {

    private final List<CasoRecord> casosCompartilhados;

    public CasoReaderThread(List<CasoRecord> casosCompartilhados) {
        super("T1-CasoReader");
        this.casosCompartilhados = casosCompartilhados;
    }

    @Override
    public void run() {
        long inicio = System.currentTimeMillis();
        List<String> log = new ArrayList<>();
        log.add("[" + getName() + "] Iniciando em " + new Date());

        try {
            Files.createDirectories(Paths.get("data/output"));

            // ── IO-BOUND 1: leitura do caso.csv ──────────────────────────────
            System.out.println("[" + getName() + "] IO-1: Lendo caso.csv...");
            List<CasoRecord> registros = new ArrayList<>();
            try (BufferedReader br = new BufferedReader(new FileReader(AppConfig.CASO_CSV_PATH))) {
                br.readLine(); // cabeçalho
                String linha;
                while ((linha = br.readLine()) != null) {
                    CasoRecord r = parseLinha(linha);
                    if (r != null && r.isLast && r.placeType.equals("state"))
                        registros.add(r);
                }
            }
            log.add("IO-1: " + registros.size() + " estados lidos do caso.csv");

            // ── CPU-BOUND 1: MD5 de cada registro ────────────────────────────
            System.out.println("[" + getName() + "] CPU-1: Calculando MD5...");
            Map<String, String> md5Map = new LinkedHashMap<>();
            for (CasoRecord r : registros)
                md5Map.put(r.state, CryptoUtil.md5(r.toJson()));
            log.add("CPU-1: MD5 calculado para " + md5Map.size() + " estados");

            // ── CPU-BOUND 2: SHA-256 de cada registro ─────────────────────────
            System.out.println("[" + getName() + "] CPU-2: Calculando SHA-256...");
            Map<String, String> sha256Map = new LinkedHashMap<>();
            for (CasoRecord r : registros)
                sha256Map.put(r.state, CryptoUtil.sha256(r.toJson()));
            log.add("CPU-2: SHA-256 calculado para " + sha256Map.size() + " estados");

            // ── CPU-BOUND 3: Ranking normalizado por confirmados ──────────────
            System.out.println("[" + getName() + "] CPU-3: Calculando ranking...");
            int maxConfirmados = registros.stream().mapToInt(r -> r.confirmed).max().orElse(1);
            List<String> ranking = registros.stream()
                .sorted((a, b) -> Integer.compare(b.confirmed, a.confirmed))
                .map(r -> String.format("%s:%.4f", r.state, (double) r.confirmed / maxConfirmados))
                .collect(Collectors.toList());
            log.add("CPU-3: Ranking calculado, líder=" + ranking.get(0));

            // ── IO-BOUND 2: grava casos_filtrados.json ────────────────────────
            System.out.println("[" + getName() + "] IO-2: Gravando casos_filtrados.json...");
            try (BufferedWriter bw = new BufferedWriter(new FileWriter(AppConfig.CASOS_JSON_PATH))) {
                bw.write("[\n");
                for (int i = 0; i < registros.size(); i++) {
                    CasoRecord r = registros.get(i);
                    bw.write(String.format(
                        "  {\"record\":%s,\"md5\":\"%s\",\"sha256\":\"%s\",\"rankScore\":%.4f}",
                        r.toJson(), md5Map.get(r.state), sha256Map.get(r.state),
                        (double) r.confirmed / maxConfirmados
                    ));
                    if (i < registros.size() - 1) bw.write(",");
                    bw.newLine();
                }
                bw.write("]");
            }
            log.add("IO-2: casos_filtrados.json gravado");

            synchronized (casosCompartilhados) {
                casosCompartilhados.addAll(registros);
            }

            // ── IO-BOUND 3: grava log da thread ──────────────────────────────
            long fim = System.currentTimeMillis();
            log.add("Tempo total: " + (fim - inicio) + "ms");
            System.out.println("[" + getName() + "] IO-3: Gravando log...");
            try (BufferedWriter bw = new BufferedWriter(new FileWriter(AppConfig.LOG_T1_PATH))) {
                for (String entry : log) bw.write(entry + "\n");
            }

            System.out.println("[" + getName() + "] Concluído em " + (fim - inicio) + "ms");

        } catch (Exception e) {
            System.err.println("[" + getName() + "] ERRO: " + e.getMessage());
            e.printStackTrace();
        }
    }

    private CasoRecord parseLinha(String linha) {
        try {
            String[] c = linha.split(",", -1);
            if (c.length < 13) return null;
            return new CasoRecord(c[0].trim(), c[1].trim(), c[2].trim(), c[3].trim(),
                parseInt(c[4]), parseInt(c[5]), "True".equalsIgnoreCase(c[7].trim()), parseDouble(c[12]));
        } catch (Exception e) { return null; }
    }

    private int parseInt(String s) { try { return Integer.parseInt(s.trim()); } catch (Exception e) { return 0; } }
    private double parseDouble(String s) { try { return Double.parseDouble(s.trim()); } catch (Exception e) { return 0.0; } }
}
