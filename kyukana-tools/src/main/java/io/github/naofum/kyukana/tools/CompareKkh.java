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

import io.github.naofum.kyukana.ConversionResult;
import io.github.naofum.kyukana.KyuKanaConverter;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * kkh の kana-jisyo を mto の代わりに（または併用して）使った場合の効果を測る実験用ツール。
 * 使い方: CompareKkh [比較用の旧仮名テキスト ...]
 */
public final class CompareKkh {
    private static final Pattern ENTRY = Pattern.compile("^(\\S+) /(\\S+)(?:\\s+;(.*))?\\s*$");
    private static final Path RES = Paths.get("kyukana", "src", "main", "resources", "io", "github", "naofum", "kyukana");

    record Entry(String modern, String old, String comment, int line) {
    }

    public static void main(String[] args) throws IOException {
        List<String> skipped = new ArrayList<>();
        Map<String, Entry> kkh = readKkh(skipped);
        Map<String, Entry> mto = readMto();
        Map<String, String> manual = readTsv(Files.newInputStream(RES.resolve("manual-dictionary.tsv")));
        Map<String, String> mtoExc = readTsv(Files.newInputStream(RES.resolve("mto-exceptions.tsv")));

        KyuKanaConverter rules = conv(manual);
        KyuKanaConverter current = conv(manual, mtoExc);

        Map<String, String> kkhExc = new LinkedHashMap<>();
        int rulesOk = 0;
        int currentOk = 0;
        List<String> currentNg = new ArrayList<>();
        for (Entry e : kkh.values()) {
            String exp = BuildDictionaries.normalize(e.modern);
            if (BuildDictionaries.normalize(rules.convert(e.old)).equals(exp)) {
                rulesOk++;
            } else {
                kkhExc.put(e.old, e.modern);
            }
            String c = current.convert(e.old);
            if (BuildDictionaries.normalize(c).equals(exp)) {
                currentOk++;
            } else {
                currentNg.add(e.old + "\t現行: " + c + "\t期待: " + e.modern
                        + (e.comment == null ? "" : "\t;" + e.comment.trim()) + "\t(" + e.line + "行)");
            }
        }
        KyuKanaConverter kkhOnly = conv(manual, kkhExc);
        Map<String, String> both = new LinkedHashMap<>(mtoExc);
        kkhExc.forEach(both::putIfAbsent);
        KyuKanaConverter merged = conv(manual, mtoExc, kkhExc);

        int kkhOnMto = 0;
        int mergedOnMto = 0;
        for (Entry e : mto.values()) {
            String exp = BuildDictionaries.normalize(e.modern);
            if (BuildDictionaries.normalize(kkhOnly.convert(e.old)).equals(exp)) {
                kkhOnMto++;
            }
            if (BuildDictionaries.normalize(merged.convert(e.old)).equals(exp)) {
                mergedOnMto++;
            }
        }
        int mergedOnKkh = 0;
        for (Entry e : kkh.values()) {
            if (BuildDictionaries.normalize(merged.convert(e.old)).equals(BuildDictionaries.normalize(e.modern))) {
                mergedOnKkh++;
            }
        }

        StringBuilder sb = new StringBuilder();
        sb.append(String.format("kkh 評価対象: %d 件（除外 %d 件）%n", kkh.size(), skipped.size()));
        sb.append(String.format("kkh を規則のみで:          %5d (%.1f%%)%n", rulesOk, 100.0 * rulesOk / kkh.size()));
        sb.append(String.format("kkh を現行（mto 辞書）で:   %5d (%.1f%%)%n", currentOk, 100.0 * currentOk / kkh.size()));
        sb.append(String.format("kkh を mto+kkh 辞書で:      %5d (%.1f%%)%n", mergedOnKkh, 100.0 * mergedOnKkh / kkh.size()));
        sb.append(String.format("mto を kkh 辞書のみで:      %5d / %d (%.1f%%)%n", kkhOnMto, mto.size(), 100.0 * kkhOnMto / mto.size()));
        sb.append(String.format("mto を mto+kkh 辞書で:      %5d / %d (%.1f%%)%n", mergedOnMto, mto.size(), 100.0 * mergedOnMto / mto.size()));
        sb.append(String.format("例外辞書の件数: mto %d / kkh %d / 併用 %d%n", mtoExc.size(), kkhExc.size(), both.size()));

        for (String a : args) {
            String text = Files.readString(Paths.get(a), StandardCharsets.UTF_8);
            int diffLines = 0;
            List<String> diffs = new ArrayList<>();
            for (String line : text.split("\n")) {
                ConversionResult x = current.convertWithMapping(line);
                ConversionResult y = merged.convertWithMapping(line);
                if (!x.text().equals(y.text())) {
                    diffLines++;
                    List<String> cx = ShowChanges.changes(line, x);
                    List<String> cy = ShowChanges.changes(line, y);
                    List<String> onlyX = new ArrayList<>(cx);
                    onlyX.removeAll(cy);
                    List<String> onlyY = new ArrayList<>(cy);
                    onlyY.removeAll(cx);
                    diffs.add("現行のみ: " + onlyX + "\n併用のみ: " + onlyY);
                }
            }
            sb.append(String.format("%n## %s: 結果が変わる行 %d%n", a, diffLines));
            diffs.forEach(d -> sb.append(d).append("\n"));
        }
        sb.append("\n## 現行（mto 辞書）で kkh と一致しないもの\n");
        currentNg.forEach(s -> sb.append(s).append('\n'));
        sb.append("\n## 除外\n");
        skipped.forEach(s -> sb.append(s).append('\n'));
        Path out = Paths.get("data", "report", "kkh-compare.txt");
        Files.writeString(out, sb.toString(), StandardCharsets.UTF_8);
        System.out.print(sb.substring(0, sb.indexOf("\n## 現行")));
    }

    @SafeVarargs
    private static KyuKanaConverter conv(Map<String, String>... dicts) {
        KyuKanaConverter.Builder b = KyuKanaConverter.builder().useBuiltinDictionary(false).convertKyujitai(false);
        for (Map<String, String> d : dicts) {
            b.addDictionary(d);
        }
        return b.build();
    }

    /** 仮名遣いの節（「新仮名使いから…」〜「混ぜ書き」の前）だけを読む。 */
    private static Map<String, Entry> readKkh(List<String> skipped) throws IOException {
        List<String> lines = Files.readAllLines(Paths.get("data", "kkh", "kana-jisyo"), StandardCharsets.UTF_8);
        Map<String, Entry> map = new LinkedHashMap<>();
        boolean in = false;
        for (int i = 0; i < lines.size(); i++) {
            String line = lines.get(i);
            if (line.startsWith(";;; ")) {
                in = line.contains("新仮名使いから歴史的仮名使い") || line.contains("かな使いではなく名詞");
                continue;
            }
            if (!in || line.isEmpty() || line.startsWith(";")) {
                continue;
            }
            Matcher m = ENTRY.matcher(line);
            if (!m.matches()) {
                continue;
            }
            Entry e = new Entry(m.group(1), m.group(2), m.group(3), i + 1);
            String why = unusable(e);
            if (why != null) {
                skipped.add(why + " " + e.old + " → " + e.modern + " (" + e.line + "行)");
                continue;
            }
            Entry prev = map.get(e.old);
            if (prev == null) {
                map.put(e.old, e);
            } else if (!BuildDictionaries.normalize(prev.modern).equals(BuildDictionaries.normalize(e.modern))) {
                skipped.add("重複 " + e.old + " → " + e.modern + "（" + prev.modern + " を採用） (" + e.line + "行)");
            }
        }
        return map;
    }

    /** 普通の入力文には現れない文字を含む項目などは使わない。 */
    private static String unusable(Entry e) {
        String all = e.old + e.modern;
        for (int k = 0; k < all.length(); ) {
            int cp = all.codePointAt(k);
            if ((cp >= 0x1B000 && cp <= 0x1B16F) || (cp >= 0xE0100 && cp <= 0xE01EF) || (cp >= 0xFE00 && cp <= 0xFE0F)) {
                return "特殊文字";
            }
            k += Character.charCount(cp);
        }
        if (e.old.matches(".*[ゝゞヽヾ〱〲〳〴〵].*")) {
            return "踊り字";
        }
        if (e.modern.matches(".*[ゐゑヰヱ].*") || e.old.matches(".*[A-Za-z!].*")) {
            return "対象外";
        }
        if (e.comment != null && e.comment.contains("△")) {
            return "△";
        }
        return null;
    }

    private static Map<String, Entry> readMto() throws IOException {
        List<String> lines = Files.readAllLines(Paths.get("data", "mto", "kana-jisyo"), StandardCharsets.UTF_8);
        Map<String, String> ignore = readTsv(Files.newInputStream(Paths.get("data", "mto-ignore.tsv")));
        Map<String, Entry> map = new LinkedHashMap<>();
        for (int i = 0; i < lines.size(); i++) {
            String line = lines.get(i);
            if (line.startsWith(";;; 変換し直しをする")) {
                break;
            }
            if (line.isEmpty() || line.startsWith(";")) {
                continue;
            }
            Matcher m = ENTRY.matcher(line);
            if (m.matches() && !ignore.containsKey(m.group(2)) && !m.group(1).matches(".*[ゐゑ].*")
                    && (m.group(3) == null || !m.group(3).contains("△"))) {
                map.putIfAbsent(m.group(2), new Entry(m.group(1), m.group(2), m.group(3), i + 1));
            }
        }
        return map;
    }

    private static Map<String, String> readTsv(InputStream in) throws IOException {
        Map<String, String> m = new LinkedHashMap<>();
        try (in) {
            for (String line : new String(in.readAllBytes(), StandardCharsets.UTF_8).split("\\R")) {
                if (line.isEmpty() || line.startsWith("#")) {
                    continue;
                }
                String[] f = line.split("\t");
                if (f.length >= 2) {
                    m.putIfAbsent(f[0], f[1]);
                }
            }
        }
        return m;
    }
}
