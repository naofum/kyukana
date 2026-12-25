/*
 * Copyright 2026 Naofumi Fukue
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package io.github.naofum.kyukana.tools;

import io.github.naofum.kyukana.KanaStyle;
import io.github.naofum.kyukana.KanaStyleDetector;
import io.github.naofum.kyukana.KyuKanaConverter;

import java.net.http.HttpClient;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 青空文庫の旧仮名版・新仮名版を使って、仮名遣いの判定（{@link KanaStyleDetector}）の精度と、
 * 新仮名の文を変換したときに起きる誤変換を調べる。
 * 使い方: AozoraDetect [組の一覧 TSV（既定 data/aozora-pairs.tsv）]
 */
public final class AozoraDetect {
    private static final Path REPORT = Paths.get("data", "report", "aozora-detect.txt");
    private static final int[] BUCKETS = {20, 50, 100, 200, 500, 1000, Integer.MAX_VALUE};

    /** 長さの区分ごと、正解の仮名遣いごとの判定結果の数。 */
    static final class Table {
        final Map<String, Map<KanaStyle, int[]>> rows = new java.util.LinkedHashMap<>();

        void add(String row, KanaStyle truth, KanaStyle got) {
            Map<KanaStyle, int[]> m = rows.computeIfAbsent(row, k -> new EnumMap<>(KanaStyle.class));
            m.computeIfAbsent(truth, k -> new int[3])[got.ordinal()]++;
        }

        void print(StringBuilder sb, String title) {
            sb.append("## ").append(title).append('\n');
            sb.append("区分\t旧仮名の文: 旧/新/不明\t\t新仮名の文: 新/旧/不明\n");
            for (Map.Entry<String, Map<KanaStyle, int[]>> e : rows.entrySet()) {
                int[] o = e.getValue().getOrDefault(KanaStyle.KYUKANA, new int[3]);
                int[] n = e.getValue().getOrDefault(KanaStyle.GENDAI, new int[3]);
                sb.append(String.format("%s\t%s\t\t%s%n", e.getKey(),
                        fmt(o[0], o[1], o[2]), fmt(n[1], n[0], n[2])));
            }
            sb.append('\n');
        }

        private static String fmt(int right, int wrong, int unknown) {
            int all = right + wrong + unknown;
            if (all == 0) {
                return "-";
            }
            return String.format("%5.1f%% / %4.1f%% / %5.1f%% (%d)", 100.0 * right / all, 100.0 * wrong / all,
                    100.0 * unknown / all, all);
        }
    }

    public static void main(String[] args) throws Exception {
        Path pairs = Paths.get(args.length > 0 ? args[0] : "data/aozora-pairs.tsv");
        HttpClient http = HttpClient.newBuilder().followRedirects(HttpClient.Redirect.NORMAL).build();
        KyuKanaConverter conv = KyuKanaConverter.getDefault();
        Table whole = new Table();
        Table lines = new Table();
        Table head = new Table();
        List<String> wrongWorks = new ArrayList<>();
        List<String> wrongLines = new ArrayList<>();
        Map<String, Integer> damage = new HashMap<>();
        Map<String, String> damageEx = new HashMap<>();
        int newLines = 0;
        int newLinesChanged = 0;
        int newLinesChangedNoHe = 0;

        for (String line : Files.readAllLines(pairs, StandardCharsets.UTF_8)) {
            if (line.isEmpty() || line.startsWith("#")) {
                continue;
            }
            String[] f = line.split("\t");
            String title = f[1];
            String oldText;
            String newText;
            try {
                oldText = AozoraEval.body(AozoraEval.fetch(http, f[5]));
                newText = AozoraEval.body(AozoraEval.fetch(http, f[6]));
            } catch (Exception e) {
                continue;
            }
            for (int k = 0; k < 2; k++) {
                String text = k == 0 ? oldText : newText;
                KanaStyle truth = k == 0 ? KanaStyle.KYUKANA : KanaStyle.GENDAI;
                KanaStyleDetector.Result r = KanaStyleDetector.score(text);
                whole.add("作品全体", truth, r.style());
                if (r.style() != truth) {
                    wrongWorks.add(truth + " " + title + " → " + r);
                }
                String first = text.substring(0, Math.min(text.length(), 500));
                head.add("冒頭 500 字", truth, KanaStyleDetector.detect(first));
                String first2 = text.substring(0, Math.min(text.length(), 2000));
                head.add("冒頭 2000 字", truth, KanaStyleDetector.detect(first2));
                for (String l : text.split("\n")) {
                    int len = l.length();
                    int b = 0;
                    while (len > BUCKETS[b]) {
                        b++;
                    }
                    String row = (b == 0 ? "～" : BUCKETS[b - 1] + 1 + "～") + (BUCKETS[b] == Integer.MAX_VALUE ? "" : BUCKETS[b] + "") + " 字";
                    KanaStyle got = KanaStyleDetector.detect(l);
                    lines.add(row, truth, got);
                    lines.add("全段落", truth, got);
                    if (got != truth && got != KanaStyle.UNKNOWN && wrongLines.size() < 400) {
                        wrongLines.add(truth + "→" + KanaStyleDetector.score(l) + "\t" + l + "\t" + title);
                    }
                    if (k == 1) {
                        newLines++;
                        String conv1 = conv.convert(l);
                        if (!conv1.equals(l)) {
                            newLinesChanged++;
                            boolean other = false;
                            for (String c : ShowChanges.changes(l, conv.convertWithMapping(l))) {
                                String key = c.substring(c.indexOf('【'), c.indexOf('】') + 1);
                                if (key.equals("【へ→え】")) {
                                    continue;
                                }
                                other = true;
                                damage.merge(key, 1, Integer::sum);
                                damageEx.putIfAbsent(key, c + "（" + title + "）");
                            }
                            if (other) {
                                newLinesChangedNoHe++;
                            }
                        }
                    }
                }
            }
        }

        StringBuilder sb = new StringBuilder();
        sb.append("# 仮名遣いの判定の評価（青空文庫の旧仮名版・新仮名版）\n\n");
        whole.print(sb, "作品全体");
        head.print(sb, "冒頭だけで判定");
        lines.print(sb, "段落ごと（改行区切り）");
        sb.append("## 新仮名の文を変換したときに変わる段落\n");
        sb.append(String.format("新仮名版の段落 %d のうち、変換で変わる段落 %d (%.1f%%)、へ→え 以外の変化がある段落 %d (%.1f%%)%n%n",
                newLines, newLinesChanged, 100.0 * newLinesChanged / newLines,
                newLinesChangedNoHe, 100.0 * newLinesChangedNoHe / newLines));
        sb.append("### へ→え 以外の変化（多い順）\n");
        damage.entrySet().stream().sorted(Map.Entry.<String, Integer>comparingByValue().reversed()).limit(80)
                .forEach(e -> sb.append(e.getValue()).append('\t').append(e.getKey()).append('\t')
                        .append(damageEx.get(e.getKey())).append('\n'));
        sb.append("\n## 判定を誤った作品\n");
        wrongWorks.forEach(s -> sb.append(s).append('\n'));
        sb.append("\n## 判定を誤った段落（不明を除く）\n");
        wrongLines.forEach(s -> sb.append(s).append('\n'));
        Files.createDirectories(REPORT.getParent());
        Files.writeString(REPORT, sb.toString(), StandardCharsets.UTF_8);
        System.out.print(sb.substring(0, sb.indexOf("### ")));
    }
}
