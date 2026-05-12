# COVID-19 Multithreading

A Java application that processes Brazilian COVID-19 data using a strict three-phase multithreading model. Each cycle reads raw CSVs, processes and transforms the data, calls the Groq LLM API (LLaMA 3.3 70B) for analysis, and generates a consolidated report — running in an infinite loop until interrupted.

---

## Project Structure

```
covid-threads/
├── src/main/java/com/covidthreads/
│   ├── Main.java                        # Entry point — infinite cycle loop
│   ├── config/
│   │   └── AppConfig.java               # Paths, constants, .env loader
│   ├── model/
│   │   ├── CasoRecord.java              # Data model: COVID cases per state
│   │   └── LeitoRecord.java             # Data model: hospital bed records
│   ├── threads/
│   │   ├── CasoReaderThread.java        # T1 — extends Thread
│   │   ├── LeitoReaderThread.java       # T2 — extends Thread
│   │   ├── CasoProcessorRunnable.java   # T3 — implements Runnable
│   │   ├── LeitoProcessorRunnable.java  # T4 — implements Runnable
│   │   ├── LLMCallerCallable.java       # T5 — implements Callable<String>
│   │   └── RelatorioCallable.java       # T6 — implements Callable<String>
│   └── util/
│       ├── CryptoUtil.java              # MD5, SHA-256, AES-128 helpers
│       └── GroqClient.java              # HTTP client for Groq API
├── data/
│   ├── caso.csv                         # Raw cases dataset (brasil.io)
│   ├── leitos_total.csv                 # Raw hospital bed dataset (DataSUS)
│   └── output/                          # Generated files (per cycle)
│       ├── casos_filtrados.json
│       ├── casos_criptografados.json
│       ├── estatisticas_casos.json
│       ├── leitos_filtrados.json
│       ├── leitos_comprimidos.gz
│       ├── estatisticas_leitos.json
│       ├── leitos_por_ano.json
│       ├── relatorio_final.txt
│       ├── thread_t1.log
│       └── thread_t2.log
├── out/                                  # Compiled .class files
└── .env                                  # Environment variables (not committed)
```

---

## Threading Model

The pipeline runs in three strictly sequential phases per cycle. Each thread is implemented with a different Java concurrency mechanism to demonstrate all three approaches.

```
┌─────────────────────────────────────────────────────────────────┐
│  PHASE 1 — Parallel (extends Thread)                            │
│                                                                 │
│  T1: CasoReaderThread    ──────────────────────────────────►   │
│  T2: LeitoReaderThread   ──────────────────────────────────►   │
│                                          join() → both done    │
└─────────────────────────────────────────────────────────────────┘
                              ▼
┌─────────────────────────────────────────────────────────────────┐
│  PHASE 2 — Parallel (implements Runnable)                       │
│                                                                 │
│  T3: CasoProcessorRunnable   ──────────────────────────────►   │
│  T4: LeitoProcessorRunnable  ──────────────────────────────►   │
│                                          join() → both done    │
└─────────────────────────────────────────────────────────────────┘
                              ▼
┌─────────────────────────────────────────────────────────────────┐
│  PHASE 3 — Sequential (implements Callable, via ExecutorService)│
│                                                                 │
│  T5: LLMCallerCallable   ───► Future<String>.get()             │
│  T6: RelatorioCallable   ───► Future<String>.get()             │
└─────────────────────────────────────────────────────────────────┘
```

Each thread performs exactly **3 IO-bound tasks** and **3 CPU-bound tasks**.

---

## Thread Responsibilities

### T1 — `CasoReaderThread` (`extends Thread`)
| # | Type | Task |
|---|------|------|
| IO-1 | IO | Read `caso.csv`, filter 27 states (`is_last=True`, `place_type=state`) |
| CPU-1 | CPU | Compute MD5 hash for each state record |
| CPU-2 | CPU | Compute SHA-256 hash for each state record |
| CPU-3 | CPU | Compute normalized confirmed-case ranking |
| IO-2 | IO | Write `casos_filtrados.json` (record + MD5 + SHA-256 + rank score) |
| IO-3 | IO | Write `thread_t1.log` |

### T2 — `LeitoReaderThread` (`extends Thread`)
| # | Type | Task |
|---|------|------|
| IO-1 | IO | Read up to 50,000 rows from `leitos_total.csv` |
| CPU-1 | CPU | AES-128 encrypt a sample of 500 records |
| IO-2 | IO | Write `leitos_filtrados.json` |
| CPU-2 | CPU | GZIP compress the JSON output |
| CPU-3 | CPU | Compute per-state average UTI/CLI occupancy stats |
| IO-3 | IO | Write `thread_t2.log` |

### T3 — `CasoProcessorRunnable` (`implements Runnable`)
| # | Type | Task |
|---|------|------|
| IO-1 | IO | Read `casos_filtrados.json` |
| CPU-1 | CPU | AES-128 encrypt all case records |
| IO-2 | IO | Write `casos_criptografados.json` |
| CPU-2 | CPU | State frequency analysis |
| CPU-3 | CPU | Sort and rank states by mortality rate |
| IO-3 | IO | Write `estatisticas_casos.json` |

### T4 — `LeitoProcessorRunnable` (`implements Runnable`)
| # | Type | Task |
|---|------|------|
| IO-1 | IO | Read `leitos_filtrados.json` |
| CPU-1 | CPU | Average UTI occupancy grouped by year |
| CPU-2 | CPU | Average CLI occupancy grouped by year |
| CPU-3 | CPU | Peak UTI occupancy detection per state |
| IO-2 | IO | Write `estatisticas_leitos.json` |
| IO-3 | IO | Write `leitos_por_ano.json` |

### T5 — `LLMCallerCallable` (`implements Callable<String>`)
| # | Type | Task |
|---|------|------|
| IO-1 | IO | Groq API call — general COVID analysis |
| IO-2 | IO | Groq API call — mortality analysis (with 3s sleep) |
| IO-3 | IO | Groq API call — hospital bed impact (with 3s sleep) |
| CPU-1 | CPU | Word frequency analysis across all LLM responses |
| CPU-2 | CPU | Extract top 10 most frequent words |
| CPU-3 | CPU | SHA-256 hash of each LLM response |

### T6 — `RelatorioCallable` (`implements Callable<String>`)
| # | Type | Task |
|---|------|------|
| IO-1 | IO | Read all JSON output files from previous threads |
| IO-2 | IO | Read execution logs from T1 and T2 |
| CPU-1 | CPU | Consolidate and cross all stats in memory |
| CPU-2 | CPU | Word frequency analysis on the full report text |
| IO-3 | IO | Write `relatorio_final.txt` |
| CPU-3 | CPU | MD5 hash of the final report (integrity check) |

---

## Cryptography

All crypto operations use only the Java standard library (`javax.crypto`, `java.security`):

| Algorithm | Usage |
|-----------|-------|
| MD5 | State record fingerprinting (T1), report integrity (T6) |
| SHA-256 | State record fingerprinting (T1), LLM response integrity (T5) |
| AES-128 ECB | Record encryption in T2 (sample) and T3 (all records) |

The AES key is configured via `AppConfig.AES_KEY` (default: `CovidThreads2024`).

---

## LLM Integration

T5 calls the **Groq API** with the **LLaMA 3.3 70B Versatile** model, making 3 sequential prompts per cycle (with a 3-second sleep between calls to respect rate limits). Each call has automatic retry with exponential backoff (up to 3 attempts, sleeping `5s × attempt`).

The client is a plain `HttpURLConnection` implementation with no external dependencies.

---

## Requirements

- Java 17+
- No external Maven/Gradle dependencies — uses only the JDK standard library

---

## Setup

**1. Configure environment variables**

Create a `.env` file in the project root:

```env
GROQ_API_KEY=your_groq_api_key_here
```

Get a free API key at [console.groq.com](https://console.groq.com).

**2. Place the raw datasets**

Put the following files in `data/`:

- `caso.csv` — from [brasil.io/dataset/covid19](https://brasil.io/dataset/covid19/)
- `leitos_total.csv` — hospital bed occupancy data (SAPS/DataSUS)

**3. Compile**

```bash
mkdir -p out
javac -d out $(find src -name "*.java")
```

---

## Usage

```bash
cd <project-root>
java -cp out com.covidthreads.Main
```

The program runs in an **infinite loop**, executing a full cycle every ~10 seconds (plus LLM latency). Press `Ctrl+C` to stop — a shutdown hook ensures the current cycle finishes before exiting.

**To generate only specific charts** (from the companion Python project):

```bash
python graficos_routes.py --grafico 1
python graficos_routes.py --grafico 2 4
```

---

## Output Files

All output files are written to `data/output/` and overwritten each cycle:

| File | Description |
|------|-------------|
| `casos_filtrados.json` | Filtered state records + MD5 + SHA-256 + rank score |
| `casos_criptografados.json` | AES-encrypted case records |
| `estatisticas_casos.json` | Total confirmed, deaths, mortality rate, ranking |
| `leitos_filtrados.json` | Filtered hospital bed records |
| `leitos_comprimidos.gz` | GZIP-compressed version of the above |
| `estatisticas_leitos.json` | Average UTI/CLI occupancy, total deaths |
| `leitos_por_ano.json` | Average UTI/CLI and peak UTI grouped by year |
| `relatorio_final.txt` | Consolidated report with LLM analysis and MD5 checksum |
| `thread_t1.log` | T1 execution log |
| `thread_t2.log` | T2 execution log |

---

## Notes

- Shared lists (`casos`, `leitos`) use `Collections.synchronizedList` and synchronized blocks to prevent race conditions between reader and processor threads.
- `leitos_total.csv` is capped at 50,000 rows per cycle (`MAX_LINHAS_LEITOS`) to keep processing time reasonable.
- The `AppConfig` class loads the Groq API key from the `GROQ_API_KEY` environment variable first, falling back to `.env` file parsing.
- Rows with `is_last=False` are excluded from case analysis to avoid double-counting accumulated data.

---

## Author

Thiago · [github.com/thiago-lq](https://github.com/thiago-lq)
