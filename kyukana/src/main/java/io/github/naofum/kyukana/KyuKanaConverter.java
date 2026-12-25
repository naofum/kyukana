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

package io.github.naofum.kyukana;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 旧仮名遣い（歴史的仮名遣い）の文を、読み上げ用に現代仮名遣いへ変換する。
 *
 * <p>インスタンスは不変で、複数スレッドから共有できる。
 *
 * <pre>{@code
 * KyuKanaConverter conv = KyuKanaConverter.getDefault();
 * conv.convert("今日は雨が降るでせう");  // → 今日は雨が降るでしょう
 * }</pre>
 */
public final class KyuKanaConverter {
    static final String RES_DIR = "/io/github/naofum/kyukana/";
    static final String[] BUILTIN_DICTIONARIES = {"manual-dictionary.tsv", "mto-exceptions.tsv", "kkh-selected.tsv"};
    static final String KYUJITAI = "kyujitai.tsv";

    private static volatile KyuKanaConverter defaultInstance;

    private final Trie dictionary;
    private final Map<Integer, String> kyujitai;
    private final boolean expandIterationMarks;
    private final KatakanaMode katakanaMode;

    private KyuKanaConverter(Builder b) {
        Map<String, String> entries = new LinkedHashMap<String, String>();
        for (Map<String, String> d : b.dictionaries) {
            putAllIfAbsent(entries, d);
        }
        if (b.useBuiltinDictionary) {
            for (String name : BUILTIN_DICTIONARIES) {
                putAllIfAbsent(entries, loadResource(name));
            }
        }
        Trie t = new Trie();
        for (Map.Entry<String, String> e : entries.entrySet()) {
            t.put(e.getKey(), e.getValue());
        }
        this.dictionary = t;

        if (b.convertKyujitai) {
            Map<Integer, String> m = new HashMap<Integer, String>();
            for (Map.Entry<String, String> e : loadResource(KYUJITAI).entrySet()) {
                String k = e.getKey();
                if (k.codePointCount(0, k.length()) == 1) {
                    m.put(k.codePointAt(0), e.getValue());
                }
            }
            this.kyujitai = Collections.unmodifiableMap(m);
        } else {
            this.kyujitai = Collections.emptyMap();
        }
        this.expandIterationMarks = b.expandIterationMarks;
        this.katakanaMode = b.katakanaMode;
    }

    /** 既定の設定（組み込み辞書あり・旧字体変換あり・踊り字展開あり・カタカナ AUTO）の変換器。 */
    public static KyuKanaConverter getDefault() {
        KyuKanaConverter c = defaultInstance;
        if (c == null) {
            synchronized (KyuKanaConverter.class) {
                c = defaultInstance;
                if (c == null) {
                    c = builder().build();
                    defaultInstance = c;
                }
            }
        }
        return c;
    }

    public static Builder builder() {
        return new Builder();
    }

    /** 変換後の文字列だけを返す。 */
    public String convert(String text) {
        return convertWithMapping(text).text();
    }

    /**
     * 文が旧仮名遣いと判定できるか（{@link KanaStyleDetector#isKyukana(CharSequence)} と同じ）。
     * 手がかりが少ない短い文では false になるので、作品やページなど長めの単位で判定するとよい。
     */
    public static boolean isKyukana(CharSequence text) {
        return KanaStyleDetector.isKyukana(text);
    }

    /** 変換後の文字列と、元の文字列との位置の対応を返す。 */
    public ConversionResult convertWithMapping(String text) {
        if (text == null) {
            throw new NullPointerException("text");
        }
        Buf b = Rules.fromSource(text, expandIterationMarks);
        b = Rules.mapKanji(b, kyujitai);
        Rules.markEligible(b, katakanaMode);
        b = Rules.applyDictionary(b, dictionary);
        b = Rules.hagyoTenko(b);
        b = Rules.longVowels(b);
        b = Rules.sokuon(b);
        if (katakanaMode == KatakanaMode.AUTO) {
            b = Rules.loanwords(b);
        }
        int[] src = java.util.Arrays.copyOf(b.src, b.len);
        return new ConversionResult(b.toString(), src, text.length());
    }

    /** 登録されている辞書の語数。 */
    public int dictionarySize() {
        return dictionary.size();
    }

    // ------------------------------------------------------------------

    private static void putAllIfAbsent(Map<String, String> to, Map<String, String> from) {
        for (Map.Entry<String, String> e : from.entrySet()) {
            if (!to.containsKey(e.getKey())) {
                to.put(e.getKey(), e.getValue());
            }
        }
    }

    private static Map<String, String> loadResource(String name) {
        InputStream in = KyuKanaConverter.class.getResourceAsStream(RES_DIR + name);
        if (in == null) {
            return Collections.emptyMap();
        }
        try {
            return parseTsv(in);
        } catch (IOException e) {
            throw new IllegalStateException("辞書を読み込めません: " + name, e);
        }
    }

    /**
     * 「旧表記 TAB 新表記」形式の UTF-8 テキストを読む。空行と # で始まる行は無視する。
     * 同じ旧表記が複数あるときは先の行が優先される。
     */
    static Map<String, String> parseTsv(InputStream in) throws IOException {
        Map<String, String> m = new LinkedHashMap<String, String>();
        BufferedReader r = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8));
        try {
            String line;
            boolean first = true;
            while ((line = r.readLine()) != null) {
                if (first && !line.isEmpty() && line.charAt(0) == '\uFEFF') {
                    line = line.substring(1);
                }
                first = false;
                if (line.isEmpty() || line.charAt(0) == '#') {
                    continue;
                }
                int tab = line.indexOf('\t');
                if (tab <= 0) {
                    continue;
                }
                String key = line.substring(0, tab);
                int tab2 = line.indexOf('\t', tab + 1);
                String value = tab2 < 0 ? line.substring(tab + 1) : line.substring(tab + 1, tab2);
                if (!m.containsKey(key)) {
                    m.put(key, value);
                }
            }
        } finally {
            r.close();
        }
        return m;
    }

    /** {@link KyuKanaConverter} の設定。 */
    public static final class Builder {
        private final List<Map<String, String>> dictionaries = new ArrayList<Map<String, String>>();
        private boolean useBuiltinDictionary = true;
        private boolean convertKyujitai = true;
        private boolean expandIterationMarks = true;
        private KatakanaMode katakanaMode = KatakanaMode.AUTO;

        private Builder() {
        }

        /**
         * 利用者の辞書を追加する（「旧表記 TAB 新表記」形式、UTF-8）。
         * 組み込み辞書より優先され、先に追加したものほど優先される。ストリームは閉じられる。
         * 旧表記と新表記を同じにすると、その語を規則による変換から保護できる。
         */
        public Builder addDictionary(InputStream in) throws IOException {
            dictionaries.add(parseTsv(in));
            return this;
        }

        /** 利用者の辞書を追加する（キー: 旧表記、値: 新表記）。 */
        public Builder addDictionary(Map<String, String> entries) {
            dictionaries.add(new LinkedHashMap<String, String>(entries));
            return this;
        }

        /** 組み込みの例外辞書を使うか（既定: true）。 */
        public Builder useBuiltinDictionary(boolean use) {
            this.useBuiltinDictionary = use;
            return this;
        }

        /** 旧字体を新字体に変換するか（既定: true）。 */
        public Builder convertKyujitai(boolean convert) {
            this.convertKyujitai = convert;
            return this;
        }

        /** 踊り字（ゝ ゞ 〳〵 など）を展開するか（既定: true）。 */
        public Builder expandIterationMarks(boolean expand) {
            this.expandIterationMarks = expand;
            return this;
        }

        /** カタカナの扱い（既定: {@link KatakanaMode#AUTO}）。 */
        public Builder katakanaMode(KatakanaMode mode) {
            if (mode == null) {
                throw new NullPointerException("mode");
            }
            this.katakanaMode = mode;
            return this;
        }

        public KyuKanaConverter build() {
            return new KyuKanaConverter(this);
        }
    }
}
