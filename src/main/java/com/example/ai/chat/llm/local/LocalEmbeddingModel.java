package com.example.ai.chat.llm.local;

import org.springframework.ai.document.Document;
import org.springframework.ai.embedding.Embedding;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.ai.embedding.EmbeddingRequest;
import org.springframework.ai.embedding.EmbeddingResponse;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Deterministic local embedding: character unigrams + bigrams for CJK, word tokens for ASCII,
 * hashed into a fixed-size vector (sublinear TF, L2 normalized). No network or API key needed.
 */
public class LocalEmbeddingModel implements EmbeddingModel {

    private static final Pattern ASCII_WORD = Pattern.compile("[a-z0-9_]+");
    private static final Pattern CJK_RUN = Pattern.compile("[\\u4e00-\\u9fff]+");

    private final int dimensions;

    public LocalEmbeddingModel(int dimensions) {
        this.dimensions = dimensions > 0 ? dimensions : 512;
    }

    public static List<String> tokenize(String text) {
        List<String> tokens = new ArrayList<>();
        if (text == null || text.isBlank()) {
            return tokens;
        }
        String norm = text.toLowerCase(Locale.ROOT);
        Matcher words = ASCII_WORD.matcher(norm);
        while (words.find()) {
            tokens.add("w:" + words.group());
        }
        Matcher runs = CJK_RUN.matcher(norm);
        while (runs.find()) {
            String run = runs.group();
            for (int i = 0; i < run.length(); i++) {
                tokens.add("u:" + run.charAt(i));
                if (i + 1 < run.length()) {
                    tokens.add("b:" + run.substring(i, i + 2));
                }
            }
        }
        return tokens;
    }

    private static double tokenWeight(String token) {
        if (token.startsWith("b:")) {
            return 1.0;
        }
        if (token.startsWith("w:")) {
            return token.length() <= 3 ? 0.6 : 1.0;
        }
        return 0.35;
    }

    public float[] embedText(String text) {
        float[] vector = new float[dimensions];
        List<String> tokens = tokenize(text);
        if (tokens.isEmpty()) {
            return vector;
        }
        Map<String, Integer> counts = new HashMap<>();
        for (String token : tokens) {
            counts.merge(token, 1, Integer::sum);
        }
        for (Map.Entry<String, Integer> e : counts.entrySet()) {
            String token = e.getKey();
            double tf = 1.0 + Math.log(e.getValue());
            double weight = tf * tokenWeight(token);
            int hash = token.hashCode();
            int idx = Math.floorMod(hash, dimensions);
            int sign = ((hash >>> 16) & 1) == 0 ? 1 : -1;
            vector[idx] += (float) (sign * weight);
        }
        double norm = 0;
        for (float v : vector) {
            norm += v * v;
        }
        norm = Math.sqrt(norm);
        if (norm > 0) {
            for (int i = 0; i < vector.length; i++) {
                vector[i] /= (float) norm;
            }
        }
        return vector;
    }

    @Override
    public EmbeddingResponse call(EmbeddingRequest request) {
        List<String> inputs = request.getInstructions();
        List<Embedding> embeddings = new ArrayList<>();
        for (int i = 0; i < inputs.size(); i++) {
            embeddings.add(new Embedding(embedText(inputs.get(i)), i));
        }
        return new EmbeddingResponse(embeddings);
    }

    @Override
    public float[] embed(Document document) {
        return embedText(document.getText());
    }

    @Override
    public float[] embed(String text) {
        return embedText(text);
    }

    @Override
    public int dimensions() {
        return dimensions;
    }

    public static double cosine(float[] a, float[] b) {
        if (a == null || b == null || a.length != b.length) {
            return 0;
        }
        double dot = 0;
        double na = 0;
        double nb = 0;
        for (int i = 0; i < a.length; i++) {
            dot += a[i] * b[i];
            na += a[i] * a[i];
            nb += b[i] * b[i];
        }
        if (na == 0 || nb == 0) {
            return 0;
        }
        return dot / (Math.sqrt(na) * Math.sqrt(nb));
    }
}
