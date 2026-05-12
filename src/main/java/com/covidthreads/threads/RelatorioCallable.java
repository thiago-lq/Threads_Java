package com.covidthreads.threads;

import com.covidthreads.config.AppConfig;
import com.covidthreads.model.CasoRecord;
import com.covidthreads.model.LeitoRecord;
import com.covidthreads.util.CryptoUtil;

import java.io.*;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.concurrent.Callable;
import java.util.stream.Collectors;

/**
 * T6 — implements Callable<String>
 *
 * IO-bound 1: Lê todos os JSONs de saída gerados pelas threads anteriores
 * IO-bound 2: Lê os logs das threads (thread_t1.log, thread_t2.log)
 * IO-bound 3: Grava relatorio_final.txt consolidado
 *
 * CPU-bound 1: Consolida e cruza todas as estatísticas em memória
 * CPU-bound 2: Análise de frequência de palavras no relatório completo
 * CPU-bound 3: Gera hash MD5 do relatório final (verificação de integridade)
 */
public class RelatorioCallable implements Callable<String> {

    private final String           respostaLLM;
    private final List<CasoRecord> casos;
    private final List<LeitoRecord> leitos;

    public RelatorioCallable(String respostaLLM, List<CasoRecord> casos, List<LeitoRecord> leitos) {
        this.respostaLLM = respostaLLM;
        this.casos       = casos;
        this.leitos      = leitos;
    }

    @Override
    public String call() throws Exception {
        String nome = Thread.currentThread().getName();
        System.out.println("[" + nome + "] Iniciando geração do relatório final...");
        long inicio = System.currentTimeMillis();

        // ── IO-BOUND 1: lê JSONs gerados pelas outras threads ─────────────────
        System.out.println("[" + nome + "] IO-1: Lendo JSONs de saída...");
        String jsonCasos   = lerArquivo(AppConfig.CASOS_STATS_PATH);
        String jsonLeitos  = lerArquivo(AppConfig.LEITOS_STATS_PATH);
        String jsonAno     = lerArquivo(AppConfig.LEITOS_ANO_PATH);

        // ── IO-BOUND 2: lê logs das threads T1 e T2 ──────────────────────────
        System.out.println("[" + nome + "] IO-2: Lendo logs das threads...");
        String logT1 = lerArquivo(AppConfig.LOG_T1_PATH);
        String logT2 = lerArquivo(AppConfig.LOG_T2_PATH);

        // ── CPU-BOUND 1: consolida estatísticas ───────────────────────────────
        System.out.println("[" + nome + "] CPU-1: Consolidando estatísticas...");
        int totalConfirmados = casos.stream().mapToInt(r -> r.confirmed).sum();
        int totalMortes      = casos.stream().mapToInt(r -> r.deaths).sum();
        double mediaMort     = casos.stream().mapToDouble(r -> r.deathRate).average().orElse(0);
        double mediaUti      = leitos.stream().filter(l -> l.ocupacaoUti > 0)
                                .mapToDouble(l -> l.ocupacaoUti).average().orElse(0);

        List<Map.Entry<String, Integer>> topEstados = casos.stream()
            .sorted((a, b) -> Integer.compare(b.confirmed, a.confirmed))
            .limit(5)
            .map(r -> Map.entry(r.state, r.confirmed))
            .collect(Collectors.toList());

        // ── CPU-BOUND 2: frequência de palavras no relatório ──────────────────
        System.out.println("[" + nome + "] CPU-2: Analisando frequência de palavras...");
        String textoCompleto = respostaLLM + " " + jsonCasos + " " + jsonLeitos;
        Map<String, Long> freq = Arrays.stream(textoCompleto.split("[\\s\\p{Punct}]+"))
            .filter(p -> p.length() > 4)
            .map(String::toLowerCase)
            .collect(Collectors.groupingBy(p -> p, Collectors.counting()));

        List<Map.Entry<String, Long>> top10 = freq.entrySet().stream()
            .sorted((a, b) -> Long.compare(b.getValue(), a.getValue()))
            .limit(10)
            .collect(Collectors.toList());

        // ── IO-BOUND 3: grava relatorio_final.txt ────────────────────────────
        System.out.println("[" + nome + "] IO-3: Gravando relatorio_final.txt...");
        String timestamp = LocalDateTime.now().format(DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm:ss"));
        StringBuilder relatorio = new StringBuilder();

        relatorio.append("=================================================================\n");
        relatorio.append("     RELATÓRIO FINAL — ANÁLISE COVID-19 BRASIL\n");
        relatorio.append("     Gerado em: ").append(timestamp).append("\n");
        relatorio.append("=================================================================\n\n");

        relatorio.append("--- MÉTRICAS GERAIS ---\n");
        relatorio.append("Total de confirmados: ").append(String.format("%,d", totalConfirmados)).append("\n");
        relatorio.append("Total de mortes:      ").append(String.format("%,d", totalMortes)).append("\n");
        relatorio.append("Média mortalidade:    ").append(String.format("%.2f%%", mediaMort * 100)).append("\n");
        relatorio.append("Média ocupação UTI:   ").append(String.format("%.2f leitos/estab.", mediaUti)).append("\n");
        relatorio.append("Estados analisados:   ").append(casos.size()).append("\n");
        relatorio.append("Registros de leitos:  ").append(leitos.size()).append("\n\n");

        relatorio.append("--- TOP 5 ESTADOS (CONFIRMADOS) ---\n");
        for (Map.Entry<String, Integer> e : topEstados)
            relatorio.append(String.format("  %-5s → %,d\n", e.getKey(), e.getValue()));

        relatorio.append("\n--- TOP 10 PALAVRAS (ANÁLISE LLM) ---\n");
        for (Map.Entry<String, Long> e : top10)
            relatorio.append(String.format("  %-20s → %d ocorrências\n", e.getKey(), e.getValue()));

        relatorio.append("\n--- DADOS POR ANO (LEITOS) ---\n");
        relatorio.append(jsonAno).append("\n");

        relatorio.append("\n--- ANÁLISE DO LLM (LLaMA 3.3 70B via Groq) ---\n");
        relatorio.append(respostaLLM).append("\n");

        relatorio.append("\n--- LOGS DAS THREADS ---\n");
        relatorio.append("T1:\n").append(logT1).append("\n");
        relatorio.append("T2:\n").append(logT2).append("\n");

        relatorio.append("=================================================================\n");
        relatorio.append("Arquivos gerados:\n");
        for (String path : new String[]{
            AppConfig.CASOS_JSON_PATH, AppConfig.CASOS_CRIPTO_PATH, AppConfig.CASOS_STATS_PATH,
            AppConfig.LEITOS_JSON_PATH, AppConfig.LEITOS_GZ_PATH, AppConfig.LEITOS_STATS_PATH,
            AppConfig.LEITOS_ANO_PATH, AppConfig.RELATORIO_PATH
        }) relatorio.append("  ").append(path).append("\n");

        String conteudo = relatorio.toString();

        try (BufferedWriter bw = new BufferedWriter(new FileWriter(AppConfig.RELATORIO_PATH))) {
            bw.write(conteudo);
        }

        // ── CPU-BOUND 3: MD5 do relatório (integridade) ───────────────────────
        System.out.println("[" + nome + "] CPU-3: Calculando MD5 do relatório...");
        String md5Relatorio = CryptoUtil.md5(conteudo);
        System.out.println("[" + nome + "] MD5 do relatório: " + md5Relatorio);

        long fim = System.currentTimeMillis();
        System.out.println("[" + nome + "] Relatório gerado em " + (fim - inicio) + "ms → " + AppConfig.RELATORIO_PATH);
        return AppConfig.RELATORIO_PATH;
    }

    private String lerArquivo(String path) {
        try (BufferedReader br = new BufferedReader(new FileReader(path))) {
            StringBuilder sb = new StringBuilder();
            String linha;
            while ((linha = br.readLine()) != null) sb.append(linha).append("\n");
            return sb.toString();
        } catch (Exception e) {
            return "[arquivo não encontrado: " + path + "]";
        }
    }
}
