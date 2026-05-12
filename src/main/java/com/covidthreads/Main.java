package com.covidthreads;

import com.covidthreads.model.CasoRecord;
import com.covidthreads.model.LeitoRecord;
import com.covidthreads.threads.*;

import java.util.*;
import java.util.concurrent.*;

/**
 * Ponto de entrada. Roda em loop infinito até Ctrl+C.
 *
 * Fluxo por ciclo:
 *  FASE 1 (paralelo):    T1 + T2  — leitura dos CSVs
 *  FASE 2 (paralelo):    T3 + T4  — processamento dos dados
 *  FASE 3 (sequencial):  T5 → T6  — LLM + relatório
 *
 * Cada thread executa 3 tarefas IO-bound e 3 tarefas CPU-bound.
 */
public class Main {

    private static volatile boolean rodando = true;

    public static void main(String[] args) throws Exception {
        System.out.println("╔══════════════════════════════════════════════╗");
        System.out.println("║   COVID-19 Multithreading — Brasil.io/DataSUS ║");
        System.out.println("╚══════════════════════════════════════════════╝");
        System.out.println("Threads disponíveis: " + Runtime.getRuntime().availableProcessors());
        System.out.println("Pressione Ctrl+C para encerrar.");
        System.out.println();

        Runtime.getRuntime().addShutdownHook(new Thread(() -> {
            System.out.println("\n[SISTEMA] Encerrando após o ciclo atual...");
            rodando = false;
        }));

        int ciclo = 0;

        while (rodando) {
            ciclo++;
            long inicioGeral = System.currentTimeMillis();

            System.out.println("┌─────────────────────────────────────────────┐");
            System.out.printf( "│  CICLO #%-37d│%n", ciclo);
            System.out.println("└─────────────────────────────────────────────┘");

            List<CasoRecord>  casos  = Collections.synchronizedList(new ArrayList<>());
            List<LeitoRecord> leitos = Collections.synchronizedList(new ArrayList<>());
            String[]          stats  = new String[1];

            // ── FASE 1: T1 e T2 em paralelo (extends Thread) ─────────────────
            System.out.println("\n>>> FASE 1: Leitura dos CSVs (T1 e T2 em paralelo)");

            CasoReaderThread  t1 = new CasoReaderThread(casos);
            LeitoReaderThread t2 = new LeitoReaderThread(leitos);
            t2.setName("T2-LeitoReader");

            t1.start(); t2.start();
            t1.join();  t2.join();

            if (!rodando) break;

            // ── FASE 2: T3 e T4 em paralelo (implements Runnable) ────────────
            System.out.println("\n>>> FASE 2: Processamento dos dados (T3 e T4 em paralelo)");

            Thread t3 = new Thread(new CasoProcessorRunnable(casos),          "T3-CasoProcessor");
            Thread t4 = new Thread(new LeitoProcessorRunnable(leitos, stats),  "T4-LeitoProcessor");

            t3.start(); t4.start();
            t3.join();  t4.join();

            if (!rodando) break;

            // ── FASE 3: T5 e T6 via Callable ─────────────────────────────────
            System.out.println("\n>>> FASE 3: LLM + relatório (T5 e T6 via Callable)");

            ExecutorService executor = Executors.newFixedThreadPool(2);

            Future<String> futureT5 = executor.submit(new LLMCallerCallable(casos, stats));
            String respostaLLM = futureT5.get();

            Future<String> futureT6 = executor.submit(new RelatorioCallable(respostaLLM, casos, leitos));
            String relatorio = futureT6.get();

            executor.shutdown();

            long tempoTotal = System.currentTimeMillis() - inicioGeral;
            System.out.println();
            System.out.println("╔══════════════════════════════════════════════╗");
            System.out.printf( "║  Ciclo #%-3d concluído em %dms%n", ciclo, tempoTotal);
            System.out.println("║  Relatório: " + relatorio);
            System.out.println("╚══════════════════════════════════════════════╝\n");

            if (rodando) {
                System.out.println("[SISTEMA] Aguardando 10s... (Ctrl+C para encerrar)\n");
                Thread.sleep(10_000);
            }
        }

        System.out.println("[SISTEMA] Encerrado após " + ciclo + " ciclo(s).");
    }
}
