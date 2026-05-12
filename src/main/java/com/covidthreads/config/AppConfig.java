package com.covidthreads.config;

import java.io.BufferedReader;
import java.io.FileReader;

public class AppConfig {

    // Entrada
    public static final String CASO_CSV_PATH        = "data/caso.csv";
    public static final String LEITOS_CSV_PATH      = "data/leitos_total.csv";

    // Saída
    public static final String CASOS_JSON_PATH      = "data/output/casos_filtrados.json";
    public static final String CASOS_CRIPTO_PATH    = "data/output/casos_criptografados.json";
    public static final String CASOS_STATS_PATH     = "data/output/estatisticas_casos.json";
    public static final String LEITOS_JSON_PATH     = "data/output/leitos_filtrados.json";
    public static final String LEITOS_GZ_PATH       = "data/output/leitos_comprimidos.gz";
    public static final String LEITOS_STATS_PATH    = "data/output/estatisticas_leitos.json";
    public static final String LEITOS_ANO_PATH      = "data/output/leitos_por_ano.json";
    public static final String RELATORIO_PATH       = "data/output/relatorio_final.txt";
    public static final String LOG_T1_PATH          = "data/output/thread_t1.log";
    public static final String LOG_T2_PATH          = "data/output/thread_t2.log";

    // Groq
    public static final String GROQ_API_KEY         = carregarToken("GROQ_API_KEY");
    public static final String GROQ_API_URL         = "https://api.groq.com/openai/v1/chat/completions";
    public static final String GROQ_MODEL           = "llama-3.3-70b-versatile";

    // Limites
    public static final int MAX_LINHAS_LEITOS       = 50_000;
    public static final int LLM_SLEEP_MS            = 3_000;
    public static final String AES_KEY              = "CovidThreads2024";

    private static String carregarToken(String chave) {
        String env = System.getenv(chave);
        if (env != null && !env.isBlank()) return env;
        try (BufferedReader br = new BufferedReader(new FileReader(".env"))) {
            String linha;
            while ((linha = br.readLine()) != null) {
                if (linha.startsWith(chave + "="))
                    return linha.substring((chave + "=").length()).trim();
            }
        } catch (Exception e) {
            System.err.println("Aviso: chave '" + chave + "' não encontrada no .env");
        }
        return null;
    }
}
