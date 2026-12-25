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
 * mto の辞書から組み込み辞書を生成し、規則エンジンの正解率を測る。
 *
 * <ul>
 *   <li>data/mto/kana-jisyo → kyukana の mto-exceptions.tsv（規則で正しく変換できない語だけ）</li>
 *   <li>data/mto/kanji-jisyo → kyukana の kyujitai.tsv（1 文字単位の旧字体表）</li>
 *   <li>評価結果 → data/report/mto-eval.txt</li>
 * </ul>
 */
public final class BuildDictionaries {
    private static final Path MTO = Paths.get("data", "mto");
    private static final Path RES = Paths.get("kyukana", "src", "main", "resources", "io", "github", "naofum", "kyukana");
    private static final Path REPORT = Paths.get("data", "report", "mto-eval.txt");
    private static final Pattern ENTRY = Pattern.compile("^(\\S+) /(\\S+)(?:\\s+;(.*))?\\s*$");

    record Entry(String modern, String old, String comment, int line) {
    }

    public static void main(String[] args) throws IOException {
        buildKyujitai();

        Map<String, String> ignore = readTsv(Files.newInputStream(Paths.get("data", "mto-ignore.tsv")));
        List<Entry> all = readKana();
        Map<String, Entry> byOld = new LinkedHashMap<>();
        List<String> skipped = new ArrayList<>();
        for (Entry e : all) {
            if (ignore.containsKey(e.old)) {
                skipped.add("除外 " + e.old + " → " + e.modern + "（" + ignore.get(e.old) + "）  (" + e.line + "行)");
                continue;
            }
            if (e.modern.matches(".*[ゐゑヰヱ].*")) {
                skipped.add("旧仮名 " + e.old + " → " + e.modern + "  (" + e.line + "行)");
                continue;
            }
            if (e.old.endsWith("つ") && e.modern.endsWith("っ") && e.comment != null && e.comment.contains("名詞")) {
                // 「手つ→手っ」のような名詞＋促音の断片は「手つだひ」「力つきる」などを誤変換するので使わない
                skipped.add("断片 " + e.old + " → " + e.modern + "  (" + e.line + "行)");
                continue;
            }
            if (e.comment != null && e.comment.contains("△")) {
                skipped.add("△    " + e.old + " → " + e.modern + "  (" + e.line + "行)");
                continue;
            }
            Entry prev = byOld.get(e.old);
            if (prev == null) {
                byOld.put(e.old, e);
            } else if (!normalize(prev.modern).equals(normalize(e.modern))) {
                skipped.add("重複 " + e.old + " → " + e.modern + "（" + prev.modern + " を採用）  (" + e.line + "行)");
            }
        }

        Map<String, String> manual;
        try (InputStream in = Files.newInputStream(RES.resolve("manual-dictionary.tsv"))) {
            manual = readTsv(in);
        }
        Map<String, String> kkh;
        try (InputStream in = Files.newInputStream(RES.resolve("kkh-selected.tsv"))) {
            kkh = readTsv(in);
        }
        KyuKanaConverter rulesOnly = KyuKanaConverter.builder()
                .useBuiltinDictionary(false)
                .convertKyujitai(false)
                .build();
        KyuKanaConverter rulesManual = KyuKanaConverter.builder()
                .useBuiltinDictionary(false)
                .addDictionary(manual)
                .addDictionary(kkh)
                .convertKyujitai(false)
                .build();

        int ok = 0;
        int okManual = 0;
        Map<String, String> exceptions = new LinkedHashMap<>();
        List<String> failures = new ArrayList<>();
        for (Entry e : byOld.values()) {
            String expected = normalize(e.modern);
            String r = rulesOnly.convert(e.old);
            if (normalize(r).equals(expected)) {
                ok++;
            }
            String rm = rulesManual.convert(e.old);
            if (normalize(rm).equals(expected)) {
                okManual++;
            } else {
                exceptions.put(e.old, e.modern);
                failures.add(e.old + "\t規則: " + rm + "\t期待: " + e.modern
                        + (e.comment == null ? "" : "\t;" + e.comment.trim()) + "\t(" + e.line + "行)");
            }
        }

        writeExceptions(exceptions);

        KyuKanaConverter full = KyuKanaConverter.builder()
                .useBuiltinDictionary(false)
                .addDictionary(manual)
                .addDictionary(exceptions)
                .addDictionary(kkh)
                .convertKyujitai(false)
                .build();
        int okFull = 0;
        List<String> residual = new ArrayList<>();
        for (Entry e : byOld.values()) {
            String r = full.convert(e.old);
            if (normalize(r).equals(normalize(e.modern))) {
                okFull++;
            } else {
                residual.add(e.old + "\t結果: " + r + "\t期待: " + e.modern + "\t(" + e.line + "行)");
            }
        }

        int n = byOld.size();
        StringBuilder sb = new StringBuilder();
        sb.append("# mto kana-jisyo による評価\n");
        sb.append(String.format("評価対象: %d 件（除外 %d 件）%n", n, skipped.size()));
        sb.append(String.format("規則のみ:            %5d / %d (%.1f%%)%n", ok, n, 100.0 * ok / n));
        sb.append(String.format("規則+手作業・kkh辞書: %5d / %d (%.1f%%)%n", okManual, n, 100.0 * okManual / n));
        sb.append(String.format("規則+全辞書:         %5d / %d (%.1f%%)%n", okFull, n, 100.0 * okFull / n));
        sb.append(String.format("生成した例外辞書:    %d 件%n%n", exceptions.size()));
        sb.append("## 全辞書でも一致しないもの\n");
        residual.forEach(s -> sb.append(s).append('\n'));
        sb.append("\n## 規則で一致しないもの（例外辞書に登録）\n");
        failures.forEach(s -> sb.append(s).append('\n'));
        sb.append("\n## 評価から除外したもの\n");
        skipped.forEach(s -> sb.append(s).append('\n'));
        Files.createDirectories(REPORT.getParent());
        Files.writeString(REPORT, sb.toString(), StandardCharsets.UTF_8);

        System.out.print(sb.substring(0, sb.indexOf("## ")));
        System.out.println("詳細: " + REPORT);
    }

    /**
     * 読み上げで区別されない違いを無視して比較する。
     * ぢ/じ・づ/ず、を/お（TTS は「を」を「お」と読む）、小書きの母音（ねぇ/ねえ）。
     */
    static String normalize(String s) {
        StringBuilder sb = new StringBuilder(s.length());
        for (char c : s.toCharArray()) {
            switch (c) {
                case 'ぢ': c = 'じ'; break;
                case 'づ': c = 'ず'; break;
                case 'ヂ': c = 'ジ'; break;
                case 'ヅ': c = 'ズ'; break;
                case 'を': c = 'お'; break;
                case 'ヲ': c = 'オ'; break;
                case 'ぁ': c = 'あ'; break;
                case 'ぃ': c = 'い'; break;
                case 'ぅ': c = 'う'; break;
                case 'ぇ': c = 'え'; break;
                case 'ぉ': c = 'お'; break;
                default: break;
            }
            sb.append(c);
        }
        return sb.toString();
    }

    private static List<Entry> readKana() throws IOException {
        List<String> lines = Files.readAllLines(MTO.resolve("kana-jisyo"), StandardCharsets.UTF_8);
        List<Entry> list = new ArrayList<>();
        for (int i = 0; i < lines.size(); i++) {
            String line = lines.get(i);
            if (line.startsWith(";;; 変換し直しをする")) {
                break; // 以降は新→旧の変換結果を直すための項目
            }
            if (line.isEmpty() || line.startsWith(";")) {
                continue;
            }
            Matcher m = ENTRY.matcher(line);
            if (m.matches()) {
                list.add(new Entry(m.group(1), m.group(2), m.group(3), i + 1));
            }
        }
        return list;
    }

    private static void buildKyujitai() throws IOException {
        List<String> lines = Files.readAllLines(MTO.resolve("kanji-jisyo"), StandardCharsets.UTF_8);
        Map<String, String> map = new LinkedHashMap<>();
        boolean inSection = false;
        for (String line : lines) {
            if (line.startsWith(";;; ")) {
                inSection = line.contains("旧字体は Unicode") || line.contains("常用ではない漢字");
                continue;
            }
            if (!inSection || line.isEmpty() || line.startsWith(";")) {
                continue;
            }
            Matcher m = ENTRY.matcher(line);
            if (!m.matches()) {
                continue;
            }
            String modern = m.group(1);
            String old = m.group(2);
            if (old.codePointCount(0, old.length()) == 1 && !old.equals(modern)) {
                map.putIfAbsent(old, modern);
            }
        }
        // mto にない旧字体の補足（常用漢字表の康熙字典体との突き合わせで見つけたもの）
        for (Map.Entry<String, String> e : readTsv(Files.newInputStream(Paths.get("data", "kyujitai-extra.tsv"))).entrySet()) {
            map.putIfAbsent(e.getKey(), e.getValue());
        }
        StringBuilder sb = new StringBuilder();
        sb.append("# 旧字体 TAB 新字体\n");
        sb.append("# 生成元: mto kanji-jisyo (https://github.com/uakms/mto) BSD-2-Clause, Copyright (c) 2014-2022, 奈幾乃\n");
        sb.append("#         と data/kyujitai-extra.tsv\n");
        sb.append("# このファイルは kyukana-tools の BuildDictionaries で生成する。直接編集しないこと。\n");
        map.forEach((k, v) -> sb.append(k).append('\t').append(v).append('\n'));
        Files.writeString(RES.resolve("kyujitai.tsv"), sb.toString(), StandardCharsets.UTF_8);
        System.out.println("旧字体表: " + map.size() + " 字");
    }

    private static void writeExceptions(Map<String, String> exceptions) throws IOException {
        StringBuilder sb = new StringBuilder();
        sb.append("# 旧仮名 TAB 新仮名（規則だけでは正しく変換できない語）\n");
        sb.append("# 生成元: mto kana-jisyo (https://github.com/uakms/mto) BSD-2-Clause, Copyright (c) 2014-2022, 奈幾乃\n");
        sb.append("# このファイルは kyukana-tools の BuildDictionaries で生成する。直接編集しないこと。\n");
        exceptions.forEach((k, v) -> sb.append(k).append('\t').append(v).append('\n'));
        Files.writeString(RES.resolve("mto-exceptions.tsv"), sb.toString(), StandardCharsets.UTF_8);
    }

    private static Map<String, String> readTsv(InputStream in) throws IOException {
        Map<String, String> m = new LinkedHashMap<>();
        for (String line : new String(in.readAllBytes(), StandardCharsets.UTF_8).split("\\R")) {
            if (line.isEmpty() || line.startsWith("#")) {
                continue;
            }
            String[] f = line.split("\t");
            if (f.length >= 2) {
                m.putIfAbsent(f[0], f[1]);
            }
        }
        return m;
    }
}
