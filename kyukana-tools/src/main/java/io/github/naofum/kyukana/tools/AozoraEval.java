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

import com.github.difflib.DiffUtils;
import com.github.difflib.algorithm.myers.MeyersDiffWithLinearSpace;
import com.github.difflib.patch.AbstractDelta;
import io.github.naofum.kyukana.KyuKanaConverter;
import io.github.naofum.kyukana.ToolSupport;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/**
 * 青空文庫で同じ作品の旧仮名版と新仮名版を突き合わせ、文単位で変換の正解率を測る。
 * <p>
 * 底本が違うため、旧仮名版（旧字体は新字体に直したもの）と新仮名版の差分が仮名だけの文を「比較できる文」とし、
 * 変換結果が新仮名版と一致するかを調べる。比較は発音を基準にし、ぢ/じ・づ/ず・を/お・小書きの母音は同じとみなす。
 * 「緩い基準」では、さらに は/わ・へ/え を同じとみなす（助詞の読みは同じなので）。
 * <p>
 * 使い方: AozoraEval [組の一覧 TSV（既定 data/aozora-pairs.tsv）]
 */
public final class AozoraEval {
    private static final Path CACHE = Paths.get("data", "aozora-cache");
    private static final Path REPORT = Paths.get("data", "report", "aozora-eval.txt");
    private static final Charset SJIS = Charset.forName("MS932");
    private static final Pattern ANNOTATION = Pattern.compile("［＃[^］]*］|《[^》]*》|[｜※]");

    /** 比較の基準。 */
    enum Mode { STRICT, LENIENT }

    /** 一つの変換方式について、作品をまたいで集計する。 */
    static final class Score {
        int ok;
        int okLenient;
        int okNeeded;
        int okNeededLenient;
    }

    record Work(String author, String title, String kind, String oldUrl, String newUrl) {
    }

    record Range(int start, int end) {
    }

    /** 1 作品分の前処理（差分の計算）の結果。 */
    record Prepared(Work work, String error, int[] n, int[] c,
                    List<AbstractDelta<Integer>> dOrig, List<AbstractDelta<Integer>> dOrigL,
                    List<AbstractDelta<Integer>> dFull, List<AbstractDelta<Integer>> dFullL,
                    List<AbstractDelta<Integer>> dRules, List<AbstractDelta<Integer>> dRulesL) {
    }

    private static Prepared prepare(Work w, HttpClient http, Map<Integer, Integer> kyujitai,
                                    KyuKanaConverter full, KyuKanaConverter rulesOnly) {
        String oldText;
        String newText;
        try {
            oldText = body(fetch(http, w.oldUrl));
            newText = body(fetch(http, w.newUrl));
        } catch (IOException | InterruptedException e) {
            return new Prepared(w, e.getMessage(), null, null, null, null, null, null, null, null);
        }
        // 踊り字は新仮名版でも使われるので、両方とも展開してから比べる
        int[] o = mapKyujitai(ToolSupport.expandIterationMarks(oldText).codePoints().toArray(), kyujitai);
        int[] n = ToolSupport.expandIterationMarks(newText).codePoints().toArray();
        int[] c = full.convert(oldText).codePoints().toArray();
        int[] r = rulesOnly.convert(oldText).codePoints().toArray();
        int[] nStrict = normalize(n, Mode.STRICT);
        int[] nLenient = normalize(n, Mode.LENIENT);
        System.out.print(".");
        return new Prepared(w, null, n, c,
                diff(normalize(o, Mode.STRICT), nStrict), diff(normalize(o, Mode.LENIENT), nLenient),
                diff(normalize(c, Mode.STRICT), nStrict), diff(normalize(c, Mode.LENIENT), nLenient),
                diff(normalize(r, Mode.STRICT), nStrict), diff(normalize(r, Mode.LENIENT), nLenient));
    }

    public static void main(String[] args) throws Exception {
        Path pairs = Paths.get(args.length > 0 ? args[0] : "data/aozora-pairs.tsv");
        List<Work> works = new ArrayList<>();
        for (String line : Files.readAllLines(pairs, StandardCharsets.UTF_8)) {
            if (line.isEmpty() || line.startsWith("#")) {
                continue;
            }
            String[] f = line.split("\t");
            works.add(new Work(f[0], f[1], f[2], f[5], f[6]));
        }
        Map<Integer, Integer> kyujitai = loadKyujitai();
        KyuKanaConverter full = KyuKanaConverter.getDefault();
        KyuKanaConverter rulesOnly = KyuKanaConverter.builder().useBuiltinDictionary(false).build();
        HttpClient http = HttpClient.newBuilder().followRedirects(HttpClient.Redirect.NORMAL).build();
        Files.createDirectories(CACHE);

        Score sFull = new Score();
        Score sRules = new Score();
        Score sNone = new Score();
        int comparable = 0;
        int needed = 0;
        int sentencesTotal = 0;
        Map<String, Integer> errorCounts = new HashMap<>();
        Map<String, List<String>> errorExamples = new HashMap<>();
        StringBuilder perWork = new StringBuilder();
        StringBuilder wrongSentences = new StringBuilder();

        List<Prepared> prepared = works.parallelStream()
                .map(w -> prepare(w, http, kyujitai, full, rulesOnly))
                .collect(Collectors.toList());
        for (Prepared p : prepared) {
            Work w = p.work;
            if (p.error != null) {
                perWork.append(String.format("%s「%s」: 取得できない (%s)%n", w.author, w.title, p.error));
                continue;
            }
            int[] n = p.n;
            int[] c = p.c;
            List<AbstractDelta<Integer>> dOrig = p.dOrig;
            List<AbstractDelta<Integer>> dOrigL = p.dOrigL;
            List<AbstractDelta<Integer>> dFull = p.dFull;
            List<AbstractDelta<Integer>> dFullL = p.dFullL;
            List<AbstractDelta<Integer>> dRules = p.dRules;
            List<AbstractDelta<Integer>> dRulesL = p.dRulesL;

            List<Range> sentences = sentences(n);
            int wComparable = 0;
            int wNeeded = 0;
            int wOk = 0;
            int wOkNeeded = 0;
            for (Range s : sentences) {
                sentencesTotal++;
                List<AbstractDelta<Integer>> orig = overlapping(dOrig, s);
                if (!comparable(orig, s)) {
                    continue;
                }
                comparable++;
                wComparable++;
                boolean need = !orig.isEmpty();
                boolean needL = !overlapping(dOrigL, s).isEmpty();
                if (need) {
                    needed++;
                    wNeeded++;
                }
                score(sNone, orig.isEmpty(), needL ? false : true, need);
                score(sRules, overlapping(dRules, s).isEmpty(), overlapping(dRulesL, s).isEmpty(), need);
                List<AbstractDelta<Integer>> errs = overlapping(dFull, s);
                score(sFull, errs.isEmpty(), overlapping(dFullL, s).isEmpty(), need);
                if (errs.isEmpty()) {
                    wOk++;
                    if (need) {
                        wOkNeeded++;
                    }
                    continue;
                }
                String sentence = str(n, s.start, s.end).replace("\n", "");
                List<String> parts = new ArrayList<>();
                for (AbstractDelta<Integer> d : errs) {
                    String key = str(c, d.getSource().getPosition(), d.getSource().getPosition() + d.getSource().size())
                            + "→" + str(n, d.getTarget().getPosition(), d.getTarget().getPosition() + d.getTarget().size());
                    String ctx = context(n, d.getTarget().getPosition(), d.getTarget().size());
                    String label = "【" + key + "】" + ctx;
                    parts.add(label);
                    errorCounts.merge(key, 1, Integer::sum);
                    List<String> ex = errorExamples.computeIfAbsent(key, k -> new ArrayList<>());
                    if (ex.size() < 3) {
                        ex.add(ctx + "（" + w.title + "）");
                    }
                }
                boolean lenientOk = overlapping(dFullL, s).isEmpty();
                wrongSentences.append(lenientOk ? "[緩OK] " : "[誤]   ").append(String.join(" ", parts))
                        .append("\t").append(sentence).append("\t").append(w.title).append('\n');
            }
            perWork.append(String.format("%s「%s」(%s): 文 %d / 比較 %d / 変換が必要 %d / 一致 %d (%.1f%%) / 必要な文で一致 %d (%.1f%%)%n",
                    w.author, w.title, w.kind, sentences.size(), wComparable, wNeeded,
                    wOk, pct(wOk, wComparable), wOkNeeded, pct(wOkNeeded, wNeeded)));
        }
        System.out.println();

        StringBuilder sb = new StringBuilder();
        sb.append("# 青空文庫の旧仮名版と新仮名版による文単位の評価\n");
        sb.append(String.format("作品 %d 組、新仮名版の文 %d、比較できる文 %d、うち変換が必要な文 %d%n%n",
                works.size(), sentencesTotal, comparable, needed));
        sb.append("                      全文（厳密/緩い）       変換が必要な文（厳密/緩い）\n");
        line(sb, "変換しない", sNone, comparable, needed);
        line(sb, "規則のみ", sRules, comparable, needed);
        line(sb, "規則+辞書（既定）", sFull, comparable, needed);
        sb.append("\n厳密: ぢ/じ・づ/ず・を/お・小書きの母音を同じとみなす。緩い: さらに は/わ・へ/え を同じとみなす。\n");
        sb.append("比較できる文: 旧仮名版（新字体に直したもの）と新仮名版の差が仮名だけの文。底本の違いによる差も一部含む。\n");

        sb.append("\n## 不一致の多い形（変換結果→新仮名版）\n");
        errorCounts.entrySet().stream()
                .sorted(Map.Entry.<String, Integer>comparingByValue().reversed())
                .limit(300)
                .forEach(e -> sb.append(e.getValue()).append('\t').append(e.getKey()).append('\t')
                        .append(String.join(" / ", errorExamples.get(e.getKey()))).append('\n'));
        sb.append("\n## 作品ごと\n").append(perWork);
        sb.append("\n## 一致しない文（[緩OK] は は/わ・へ/え の違いだけのもの）\n").append(wrongSentences);
        Files.createDirectories(REPORT.getParent());
        Files.writeString(REPORT, sb.toString(), StandardCharsets.UTF_8);
        System.out.print(sb.substring(0, sb.indexOf("\n## ")));
    }

    private static void score(Score s, boolean ok, boolean okLenient, boolean need) {
        if (ok) {
            s.ok++;
        }
        if (okLenient) {
            s.okLenient++;
        }
        if (need) {
            if (ok) {
                s.okNeeded++;
            }
            if (okLenient) {
                s.okNeededLenient++;
            }
        }
    }

    private static void line(StringBuilder sb, String name, Score s, int all, int need) {
        sb.append(String.format("%-14s  %5.1f%% / %5.1f%%           %5.1f%% / %5.1f%%%n", name,
                pct(s.ok, all), pct(s.okLenient, all), pct(s.okNeeded, need), pct(s.okNeededLenient, need)));
    }

    private static double pct(int a, int b) {
        return b == 0 ? 0 : 100.0 * a / b;
    }

    private static List<AbstractDelta<Integer>> diff(int[] a, int[] b) {
        List<Integer> la = new ArrayList<>(a.length);
        for (int x : a) {
            la.add(x);
        }
        List<Integer> lb = new ArrayList<>(b.length);
        for (int x : b) {
            lb.add(x);
        }
        return DiffUtils.diff(la, lb, new MeyersDiffWithLinearSpace<>()).getDeltas();
    }

    /** 新仮名版の範囲 s に掛かる差分。 */
    private static List<AbstractDelta<Integer>> overlapping(List<AbstractDelta<Integer>> deltas, Range s) {
        List<AbstractDelta<Integer>> out = new ArrayList<>();
        for (AbstractDelta<Integer> d : deltas) {
            int ts = d.getTarget().getPosition();
            int te = ts + d.getTarget().size();
            boolean hit = te > ts ? ts < s.end && te > s.start : ts > s.start && ts < s.end;
            if (hit) {
                out.add(d);
            }
        }
        return out;
    }

    /** 旧仮名版との差が仮名だけで、文の大部分が対応している文だけを比較対象にする。 */
    private static boolean comparable(List<AbstractDelta<Integer>> deltas, Range s) {
        int len = s.end - s.start;
        if (len < 2) {
            return false;
        }
        int changed = 0;
        for (AbstractDelta<Integer> d : deltas) {
            for (int cp : d.getSource().getLines()) {
                if (!isKana(cp)) {
                    return false;
                }
            }
            for (int cp : d.getTarget().getLines()) {
                if (!isKana(cp)) {
                    return false;
                }
            }
            changed += Math.max(d.getSource().size(), d.getTarget().size());
        }
        return changed * 3 < len;
    }

    private static boolean isKana(int cp) {
        return (cp >= 0x3041 && cp <= 0x309F) || (cp >= 0x30A1 && cp <= 0x30FF) || cp == 'ー'
                || (cp >= 0x3031 && cp <= 0x3035) || cp == '／' || cp == '＼' || cp == '″';
    }

    private static int[] normalize(int[] s, Mode mode) {
        int[] out = new int[s.length];
        for (int i = 0; i < s.length; i++) {
            int cp = s[i];
            switch (cp) {
                case 'ぢ': cp = 'じ'; break;
                case 'づ': cp = 'ず'; break;
                case 'を': cp = 'お'; break;
                case 'ヂ': cp = 'ジ'; break;
                case 'ヅ': cp = 'ズ'; break;
                case 'ヲ': cp = 'オ'; break;
                case 'ぁ': cp = 'あ'; break;
                case 'ぃ': cp = 'い'; break;
                case 'ぅ': cp = 'う'; break;
                case 'ぇ': cp = 'え'; break;
                case 'ぉ': cp = 'お'; break;
                default:
                    if (mode == Mode.LENIENT) {
                        if (cp == 'は') {
                            cp = 'わ';
                        } else if (cp == 'へ') {
                            cp = 'え';
                        } else if (cp == 'ハ') {
                            cp = 'ワ';
                        } else if (cp == 'ヘ') {
                            cp = 'エ';
                        }
                    }
            }
            out[i] = cp;
        }
        return out;
    }

    /** 新仮名版を文に分ける（句点・感嘆符・疑問符・改行の後）。 */
    private static List<Range> sentences(int[] n) {
        List<Range> out = new ArrayList<>();
        int start = 0;
        for (int i = 0; i < n.length; i++) {
            int cp = n[i];
            boolean end = cp == '\n' || cp == '。' || cp == '！' || cp == '？';
            if (end) {
                int e = i + 1;
                while (e < n.length && (n[e] == '」' || n[e] == '』' || n[e] == '）')) {
                    e++;
                }
                if (e > start) {
                    out.add(new Range(start, e));
                }
                start = e;
                i = e - 1;
            }
        }
        if (start < n.length) {
            out.add(new Range(start, n.length));
        }
        return out;
    }

    private static String str(int[] cps, int from, int to) {
        return new String(cps, Math.max(0, from), Math.max(0, Math.min(cps.length, to) - Math.max(0, from)));
    }

    private static String context(int[] n, int pos, int size) {
        return (str(n, pos - 4, pos) + "［" + str(n, pos, pos + size) + "］" + str(n, pos + size, pos + size + 4))
                .replace("\n", "↵");
    }

    private static int[] mapKyujitai(int[] s, Map<Integer, Integer> map) {
        int[] out = s.clone();
        for (int i = 0; i < out.length; i++) {
            out[i] = map.getOrDefault(out[i], out[i]);
        }
        return out;
    }

    private static Map<Integer, Integer> loadKyujitai() throws IOException {
        Map<Integer, Integer> m = new HashMap<>();
        try (InputStream in = KyuKanaConverter.class.getResourceAsStream("kyujitai.tsv")) {
            for (String line : new String(in.readAllBytes(), StandardCharsets.UTF_8).split("\\R")) {
                if (line.isEmpty() || line.startsWith("#")) {
                    continue;
                }
                String[] f = line.split("\t");
                if (f.length >= 2 && f[0].codePointCount(0, f[0].length()) == 1) {
                    m.put(f[0].codePointAt(0), f[1].codePointAt(0));
                }
            }
        }
        return m;
    }

    /** zip を取得（キャッシュあり）して、中のテキストを返す。 */
    private static String fetch(HttpClient http, String url) throws IOException, InterruptedException {
        Path cached = CACHE.resolve(url.substring(url.lastIndexOf('/') + 1));
        if (!Files.exists(cached)) {
            HttpResponse<byte[]> res = http.send(HttpRequest.newBuilder(URI.create(url)).build(),
                    HttpResponse.BodyHandlers.ofByteArray());
            if (res.statusCode() != 200) {
                throw new IOException("HTTP " + res.statusCode() + " " + url);
            }
            Files.write(cached, res.body());
        }
        try (ZipInputStream zin = new ZipInputStream(Files.newInputStream(cached), SJIS)) {
            for (ZipEntry e; (e = zin.getNextEntry()) != null; ) {
                if (e.getName().toLowerCase().endsWith(".txt")) {
                    ByteArrayOutputStream bo = new ByteArrayOutputStream();
                    zin.transferTo(bo);
                    return new String(bo.toByteArray(), SJIS);
                }
            }
        }
        throw new IOException("zip にテキストがない: " + url);
    }

    /** 青空文庫の書式から本文だけを取り出し、注記・ルビを除く。 */
    static String body(String text) {
        List<String> lines = List.of(text.split("\\r?\\n"));
        int start = 0;
        int dashes = 0;
        for (int i = 0; i < Math.min(lines.size(), 80); i++) {
            if (lines.get(i).startsWith("------")) {
                dashes++;
                if (dashes == 2) {
                    start = i + 1;
                    break;
                }
            }
        }
        if (dashes < 2) {
            start = 0;
            while (start < lines.size() && !lines.get(start).isBlank()) {
                start++;
            }
        }
        List<String> out = new ArrayList<>();
        for (int i = start; i < lines.size(); i++) {
            String l = lines.get(i);
            if (l.startsWith("底本：") || l.startsWith("底本:")) {
                break;
            }
            l = ANNOTATION.matcher(l).replaceAll("").strip();
            l = l.replaceAll("^[\\s　]+", "");
            if (!l.isEmpty()) {
                out.add(l);
            }
        }
        return out.stream().collect(Collectors.joining("\n"));
    }
}
