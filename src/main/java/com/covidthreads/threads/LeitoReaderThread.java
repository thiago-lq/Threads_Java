package com.covidthreads.threads;

import com.covidthreads.config.AppConfig;
import com.covidthreads.model.LeitoRecord;
import com.covidthreads.util.CryptoUtil;

import java.io.*;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.*;
import java.util.stream.Collectors;
import java.util.zip.GZIPOutputStream;

/**
 * T2 — extends Thread
 *
 * IO-bound 1: Lê leitos_total.csv
 * IO-bound 2: Grava leitos_filtrados.json
 * IO-bound 3: Grava log de execução (thread_t2.log)
 *
 * CPU-bound 1: Criptografa amostra de registros com AES-128
 * CPU-bound 2: Comprime o JSON de leitos com GZIP
 * CPU-bound 3: Calcula estatísticas de ocupação por estado
 */
public class LeitoReaderThread extends Thread {

    private final List<LeitoRecord> leitosCompartilhados;

    public LeitoReaderThread(List<LeitoRecord> leitosCompartilhados) {
        super("T2-LeitoReader");
        this.leitosCompartilhados = leitosCompartilhados;
    }

    @Override
    public void run() {
        long inicio = System.currentTimeMillis();
        List<String> log = new ArrayList<>();
        log.add("[" + getName() + "] Iniciando em " + new Date());

        try {
            // ── IO-BOUND 1: leitura do leitos_total.csv ───────────────────────
            System.out.println("[" + getName() + "] IO-1: Lendo leitos_total.csv...");
            List<LeitoRecord> registros = new ArrayList<>();
            try (BufferedReader br = new BufferedReader(new FileReader(AppConfig.LEITOS_CSV_PATH))) {
                br.readLine();
                String linha;
                int count = 0;
                while ((linha = br.readLine()) != null && count < AppConfig.MAX_LINHAS_LEITOS) {
                    LeitoRecord r = parseLinha(linha);
                    if (r != null) { registros.add(r); count++; }
                }
            }
            log.add("IO-1: " + registros.size() + " registros lidos de leitos_total.csv");

            // ── CPU-BOUND 1: AES nos primeiros 500 registros ─────────────────
            System.out.println("[" + getName() + "] CPU-1: Criptografando amostra com AES...");
            int amostra = Math.min(500, registros.size());
            List<String> aesResults = new ArrayList<>();
            for (int i = 0; i < amostra; i++)
                aesResults.add(CryptoUtil.aesEncrypt(registros.get(i).toJson()));
            log.add("CPU-1: AES aplicado em " + amostra + " registros");

            // ── IO-BOUND 2: grava leitos_filtrados.json ───────────────────────
            System.out.println("[" + getName() + "] IO-2: Gravando leitos_filtrados.json...");
            try (BufferedWriter bw = new BufferedWriter(new FileWriter(AppConfig.LEITOS_JSON_PATH))) {
                bw.write("[\n");
                for (int i = 0; i < registros.size(); i++) {
                    bw.write("  " + registros.get(i).toJson());
                    if (i < registros.size() - 1) bw.write(",");
                    bw.newLine();
                }
                bw.write("]");
            }
            log.add("IO-2: leitos_filtrados.json gravado");

            // ── CPU-BOUND 2: compressão GZIP ─────────────────────────────────
            System.out.println("[" + getName() + "] CPU-2: Comprimindo com GZIP...");
            byte[] jsonBytes = Files.readAllBytes(Paths.get(AppConfig.LEITOS_JSON_PATH));
            try (GZIPOutputStream gz = new GZIPOutputStream(new FileOutputStream(AppConfig.LEITOS_GZ_PATH))) {
                gz.write(jsonBytes);
            }
            long originalSize = jsonBytes.length;
            long gzSize = Files.size(Paths.get(AppConfig.LEITOS_GZ_PATH));
            log.add(String.format("CPU-2: GZIP: %d bytes → %d bytes (%.1f%% redução)",
                originalSize, gzSize, (1.0 - (double) gzSize / originalSize) * 100));

            // ── CPU-BOUND 3: estatísticas por estado ──────────────────────────
            System.out.println("[" + getName() + "] CPU-3: Calculando estatísticas por estado...");
            Map<String, double[]> porEstado = new LinkedHashMap<>();
            for (LeitoRecord r : registros) {
                porEstado.computeIfAbsent(r.estado, k -> new double[3]);
                double[] acc = porEstado.get(r.estado);
                acc[0] += r.ocupacaoUti;
                acc[1] += r.ocupacaoCli;
                acc[2]++;
            }
            log.add("CPU-3: Estatísticas calculadas para " + porEstado.size() + " estados");

            synchronized (leitosCompartilhados) {
                leitosCompartilhados.addAll(registros);
            }

            // ── IO-BOUND 3: grava log ─────────────────────────────────────────
            long fim = System.currentTimeMillis();
            log.add("Tempo total: " + (fim - inicio) + "ms");
            System.out.println("[" + getName() + "] IO-3: Gravando log...");
            try (BufferedWriter bw = new BufferedWriter(new FileWriter(AppConfig.LOG_T2_PATH))) {
                for (String entry : log) bw.write(entry + "\n");
            }

            System.out.println("[" + getName() + "] Concluído em " + (fim - inicio) + "ms");

        } catch (Exception e) {
            System.err.println("[" + getName() + "] ERRO: " + e.getMessage());
            e.printStackTrace();
        }
    }

    private LeitoRecord parseLinha(String linha) {
        try {
            linha = linha.replace("\r", "").replace("\t", "");
            String[] c = linha.split(",", -1);
            if (c.length < 22) return null;
            if ("True".equalsIgnoreCase(c[22].trim())) return null;
            double uti = parseDouble(c[5]) + parseDouble(c[7]);
            double cli = parseDouble(c[4]) + parseDouble(c[6]);
            if (uti < 0) uti = 0;
            if (cli < 0) cli = 0;
            String estado = c[20].trim();
            if (estado.isEmpty()) return null;
            return new LeitoRecord(
                c[2].trim().replace("T03:00:00.000Z", ""),
                estado, c[21].trim(), uti, cli,
                Math.max(0, parseDouble(c[14])),
                Math.max(0, parseDouble(c[15]))
            );
        } catch (Exception e) { return null; }
    }

    private double parseDouble(String s) { try { return Double.parseDouble(s.trim()); } catch (Exception e) { return 0.0; } }
}
