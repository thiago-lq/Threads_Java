package com.covidthreads.threads;

import com.covidthreads.config.AppConfig;
import com.covidthreads.model.CasoRecord;
import com.covidthreads.util.CryptoUtil;
import com.covidthreads.util.GroqClient;

import java.util.*;
import java.util.concurrent.Callable;
import java.util.stream.Collectors;

/**
 * T5 — implements Callable<String>
 *
 * IO-bound 1: Chama LLM — análise geral dos dados COVID
 * IO-bound 2: Chama LLM — análise de mortalidade (com sleep)
 * IO-bound 3: Chama LLM — análise de leitos (com sleep)
 *
 * CPU-bound 1: Análise de frequência de palavras nas respostas
 * CPU-bound 2: Extrai top 10 palavras mais frequentes
 * CPU-bound 3: Gera hash SHA-256 de cada resposta do LLM
 */
public class LLMCallerCallable implements Callable<String> {

    private final List<CasoRecord> casos;
    private final String[]         statsLeitos;

    public LLMCallerCallable(List<CasoRecord> casos, String[] statsLeitos) {
        this.casos      = casos;
        this.statsLeitos = statsLeitos;
    }

    @Override
    public String call() throws Exception {
        String nome = Thread.currentThread().getName();
        System.out.println("[" + nome + "] Iniciando chamadas ao LLM...");

        int totalConfirmados = casos.stream().mapToInt(r -> r.confirmed).sum();
        int totalMortes      = casos.stream().mapToInt(r -> r.deaths).sum();
        double mediaMort     = casos.stream().mapToDouble(r -> r.deathRate).average().orElse(0);
        String piorEstado    = casos.stream().max(Comparator.comparingInt(r -> r.confirmed))
                                .map(r -> r.state).orElse("N/A");

        String statsCasos  = String.format(
            "{totalConfirmados:%d, totalMortes:%d, mediaMortalidade:%.4f, piorEstado:%s}",
            totalConfirmados, totalMortes, mediaMort, piorEstado
        );
        String statsLeitos = this.statsLeitos[0] != null ? this.statsLeitos[0] : "{}";

        List<String> respostas = new ArrayList<>();

        // ── IO-BOUND 1: chamada LLM análise geral ────────────────────────────
        System.out.println("[" + nome + "] IO-1: Chamada 1/3 ao LLM (análise geral)...");
        String r1 = chamarComRetry(
            "Analise os seguintes dados de COVID-19 do Brasil em português: CASOS=" + statsCasos +
            " LEITOS=" + statsLeitos + ". Resuma os pontos críticos.", nome);
        respostas.add(r1);

        Thread.sleep(AppConfig.LLM_SLEEP_MS);

        // ── IO-BOUND 2: chamada LLM mortalidade ──────────────────────────────
        System.out.println("[" + nome + "] IO-2: Chamada 2/3 ao LLM (mortalidade)...");
        String r2 = chamarComRetry(
            "Com base nos dados de COVID-19 do Brasil: " + statsCasos +
            ", explique em português o que a taxa de mortalidade revela sobre a gestão da pandemia.", nome);
        respostas.add(r2);

        Thread.sleep(AppConfig.LLM_SLEEP_MS);

        // ── IO-BOUND 3: chamada LLM leitos ───────────────────────────────────
        System.out.println("[" + nome + "] IO-3: Chamada 3/3 ao LLM (leitos)...");
        String r3 = chamarComRetry(
            "Descreva em português o impacto nos leitos de UTI durante a pandemia de COVID-19 no Brasil " +
            "com base nesses dados: " + statsLeitos, nome);
        respostas.add(r3);

        // ── CPU-BOUND 1: frequência de palavras ───────────────────────────────
        System.out.println("[" + nome + "] CPU-1: Analisando frequência de palavras...");
        String textoTotal = String.join(" ", respostas);
        Map<String, Long> freq = Arrays.stream(textoTotal.split("[\\s\\p{Punct}]+"))
            .filter(p -> p.length() > 4)
            .map(String::toLowerCase)
            .collect(Collectors.groupingBy(p -> p, Collectors.counting()));

        // ── CPU-BOUND 2: top 10 palavras ──────────────────────────────────────
        System.out.println("[" + nome + "] CPU-2: Extraindo top 10 palavras...");
        List<Map.Entry<String, Long>> top10 = freq.entrySet().stream()
            .sorted((a, b) -> Long.compare(b.getValue(), a.getValue()))
            .limit(10)
            .collect(Collectors.toList());

        // ── CPU-BOUND 3: SHA-256 de cada resposta ────────────────────────────
        System.out.println("[" + nome + "] CPU-3: Calculando SHA-256 das respostas...");
        List<String> hashes = new ArrayList<>();
        for (String resp : respostas)
            hashes.add(CryptoUtil.sha256(resp));

        // Monta resultado completo
        StringBuilder resultado = new StringBuilder();
        resultado.append("=== ANÁLISE GERAL ===\n").append(r1).append("\n\n");
        resultado.append("=== ANÁLISE DE MORTALIDADE ===\n").append(r2).append("\n\n");
        resultado.append("=== ANÁLISE DE LEITOS ===\n").append(r3).append("\n\n");
        resultado.append("=== TOP 10 PALAVRAS ===\n");
        for (Map.Entry<String, Long> e : top10)
            resultado.append(String.format("  %-20s → %d\n", e.getKey(), e.getValue()));
        resultado.append("\n=== HASHES SHA-256 DAS RESPOSTAS ===\n");
        for (int i = 0; i < hashes.size(); i++)
            resultado.append("  Resposta ").append(i + 1).append(": ").append(hashes.get(i)).append("\n");

        System.out.println("[" + nome + "] Todas as chamadas ao LLM concluídas");
        return resultado.toString();
    }

    private String chamarComRetry(String prompt, String nome) {
        for (int i = 1; i <= 3; i++) {
            try {
                return GroqClient.chat(prompt);
            } catch (Exception e) {
                System.err.println("[" + nome + "] Tentativa " + i + " falhou: " + e.getMessage());
                if (i < 3) try { Thread.sleep(5_000L * i); } catch (InterruptedException ie) { Thread.currentThread().interrupt(); }
            }
        }
        return "[Erro: LLM não respondeu após 3 tentativas]";
    }
}
