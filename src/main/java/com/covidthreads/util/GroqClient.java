package com.covidthreads.util;

import com.covidthreads.config.AppConfig;

import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.Scanner;

public class GroqClient {

    public static String chat(String userMessage) throws Exception {
        URL url = new URL(AppConfig.GROQ_API_URL);
        HttpURLConnection conn = (HttpURLConnection) url.openConnection();
        conn.setRequestMethod("POST");
        conn.setRequestProperty("Authorization", "Bearer " + AppConfig.GROQ_API_KEY);
        conn.setRequestProperty("Content-Type", "application/json");
        conn.setDoOutput(true);
        conn.setConnectTimeout(30_000);
        conn.setReadTimeout(60_000);

        String safeMessage = userMessage
            .replace("\\", "\\\\")
            .replace("\"", "'")
            .replace("\n", " ")
            .replace("\r", "");

        String body = "{\"model\":\"" + AppConfig.GROQ_MODEL + "\","
            + "\"max_tokens\":512,"
            + "\"messages\":[{\"role\":\"user\",\"content\":\"" + safeMessage + "\"}]}";

        try (OutputStream os = conn.getOutputStream()) {
            os.write(body.getBytes(StandardCharsets.UTF_8));
        }

        int status = conn.getResponseCode();
        var stream = (status >= 200 && status < 300) ? conn.getInputStream() : conn.getErrorStream();

        String response;
        try (Scanner sc = new Scanner(stream, StandardCharsets.UTF_8)) {
            response = sc.useDelimiter("\\A").next();
        }

        if (status < 200 || status >= 300)
            throw new RuntimeException("Groq API error " + status + ": " + response);

        int idx = response.indexOf("\"content\":\"");
        if (idx == -1) return "Sem conteúdo: " + response;

        int start = idx + 11;
        int end = response.indexOf("\"", start);
        while (end > 0 && response.charAt(end - 1) == '\\')
            end = response.indexOf("\"", end + 1);

        return response.substring(start, end)
            .replace("\\n", "\n")
            .replace("\\'", "'")
            .replace("\\\\", "\\");
    }
}
