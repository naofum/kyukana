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

import java.util.Map;

/** 旧仮名遣い→現代仮名遣いの変換規則。各段階は Buf を受け取り新しい Buf を返す。 */
final class Rules {
    private Rules() {
    }

    // ------------------------------------------------------------------
    // 0. 入力の取り込みと踊り字の展開
    // ------------------------------------------------------------------

    static Buf fromSource(String s, boolean expandMarks) {
        Buf b = new Buf(s.length() + 16);
        int i = 0;
        while (i < s.length()) {
            char ch = s.charAt(i);
            if (expandMarks) {
                if ((ch == 'ゝ' || ch == 'ゞ' || ch == 'ヽ' || ch == 'ヾ') && repeatKana(b, ch, i)) {
                    i++;
                    continue;
                }
                int mark = kunojiten(s, i);
                if (mark != 0) {
                    int markLen = mark & 0xFF;
                    if (repeatUnit(b, (mark & 0x100) != 0, i)) {
                        i += markLen;
                        continue;
                    }
                }
            }
            b.add(ch, i, 0);
            i++;
        }
        return b;
    }

    /** ゝゞヽヾ: 直前の仮名を繰り返す。 */
    private static boolean repeatKana(Buf b, char mark, int srcIndex) {
        char prev = b.at(b.len - 1);
        if (!KanaChars.isHiragana(prev) && !KanaChars.isConvertibleKatakana(prev)) {
            return false;
        }
        char h = KanaChars.unvoice(KanaChars.toHiragana(prev));
        if (mark == 'ゞ' || mark == 'ヾ') {
            h = KanaChars.voice(h);
        }
        boolean kata = mark == 'ヽ' || mark == 'ヾ';
        b.add(kata ? KanaChars.toKatakana(h) : h, srcIndex, 0);
        return true;
    }

    /**
     * くの字点の検出。戻り値は (長さ | 濁点なら 0x100)。該当しなければ 0。
     * 〱 〲 〳〵 〴〵 と、青空文庫の「／＼」「／″＼」に対応する。
     */
    private static int kunojiten(String s, int i) {
        char ch = s.charAt(i);
        char n1 = i + 1 < s.length() ? s.charAt(i + 1) : '\0';
        char n2 = i + 2 < s.length() ? s.charAt(i + 2) : '\0';
        if (ch == '〱') {
            return 1;
        }
        if (ch == '〲') {
            return 1 | 0x100;
        }
        if (ch == '〳' && n1 == '〵') {
            return 2;
        }
        if (ch == '〴' && n1 == '〵') {
            return 2 | 0x100;
        }
        if (ch == '／' && n1 == '＼') {
            return 2;
        }
        if (ch == '／' && (n1 == '″' || n1 == '゛') && n2 == '＼') {
            return 3 | 0x100;
        }
        return 0;
    }

    /** くの字点: 直前の 1〜2 文字（漢字なら 1 字、仮名なら 2 字まで）を繰り返す。 */
    private static boolean repeatUnit(Buf b, boolean voiced, int srcIndex) {
        int last = b.len - 1;
        if (last < 0) {
            return false;
        }
        int start;
        char lc = b.c[last];
        if (KanaChars.isKanji(lc)) {
            start = (Character.isLowSurrogate(lc) && last > 0) ? last - 1 : last;
        } else if (KanaChars.isHiragana(lc) || KanaChars.isConvertibleKatakana(lc)) {
            start = last;
            char pc = b.at(last - 1);
            if (KanaChars.isHiragana(pc) || KanaChars.isConvertibleKatakana(pc) || KanaChars.isKanji(pc)) {
                start = last - 1;
            }
        } else {
            return false;
        }
        int end = b.len;
        for (int k = start; k < end; k++) {
            char ch = b.c[k];
            if (voiced && k == start) {
                if (KanaChars.isHiragana(ch)) {
                    ch = KanaChars.voice(ch);
                } else if (KanaChars.isConvertibleKatakana(ch)) {
                    ch = KanaChars.toKatakana(KanaChars.voice(KanaChars.toHiragana(ch)));
                }
            }
            b.add(ch, srcIndex, 0);
        }
        return true;
    }

    // ------------------------------------------------------------------
    // 1. 旧字体→新字体
    // ------------------------------------------------------------------

    static Buf mapKanji(Buf in, Map<Integer, String> map) {
        if (map == null || map.isEmpty()) {
            return in;
        }
        Buf out = new Buf(in.len);
        int i = 0;
        while (i < in.len) {
            char ch = in.c[i];
            int cp = ch;
            int width = 1;
            if (Character.isHighSurrogate(ch) && i + 1 < in.len && Character.isLowSurrogate(in.c[i + 1])) {
                cp = Character.toCodePoint(ch, in.c[i + 1]);
                width = 2;
            }
            String repl = map.get(cp);
            if (repl == null) {
                for (int k = 0; k < width; k++) {
                    out.copy(in, i + k);
                }
            } else {
                for (int k = 0; k < repl.length(); k++) {
                    out.add(repl.charAt(k), in.src[i], in.flags[i]);
                }
            }
            i += width;
        }
        return out;
    }

    // ------------------------------------------------------------------
    // 2. 規則の対象となる仮名の判定
    // ------------------------------------------------------------------

    static void markEligible(Buf b, KatakanaMode mode) {
        int i = 0;
        while (i < b.len) {
            char ch = b.c[i];
            if (KanaChars.isHiragana(ch)) {
                b.flags[i] |= Buf.ELIG;
                i++;
            } else if (KanaChars.isConvertibleKatakana(ch)) {
                int s = i;
                while (i < b.len && (KanaChars.isConvertibleKatakana(b.c[i]) || b.c[i] == 'ー')) {
                    i++;
                }
                boolean elig = mode == KatakanaMode.ALWAYS
                        || (mode == KatakanaMode.AUTO && b.isKanjiAt(s - 1));
                if (elig) {
                    for (int k = s; k < i; k++) {
                        if (KanaChars.isConvertibleKatakana(b.c[k])) {
                            b.flags[k] |= Buf.ELIG;
                        }
                    }
                }
            } else {
                i++;
            }
        }
    }

    // ------------------------------------------------------------------
    // 3. 例外辞書（最長一致）
    // ------------------------------------------------------------------

    static Buf applyDictionary(Buf in, Trie trie) {
        if (trie == null || trie.size() == 0) {
            return in;
        }
        Buf out = new Buf(in.len);
        String[] val = new String[1];
        int i = 0;
        while (i < in.len) {
            // 漢字の直後のハ行は送り仮名なので、語頭のハ行を想定した辞書の語（ひつかけ など）は使わない
            boolean okurigana = in.isKanjiAt(i - 1) && HA.indexOf(KanaChars.toHiragana(in.c[i])) >= 0;
            int n = okurigana || !isDictionaryBoundary(in, i) ? 0 : trie.longestMatch(in, i, val);
            if (n > 0) {
                emitAligned(out, in, i, i + n, val[0], Buf.LOCKED);
                i += n;
            } else {
                out.copy(in, i);
                i++;
            }
        }
        return out;
    }

    /** 直前がこれらの仮名なら、ひらがなで始まる辞書の語を語頭として照合してよい。 */
    private static final String DICT_PREV_PARTICLES = "をがはもにでの";

    /**
     * i 文字目から辞書を照合してよいか。
     * ひらがなで始まる語は、仮名の途中（ときはまる → ×きわまる、子どもらは → ×もらわ）では照合しない。
     * 「つて」「つた」などの促音で始まる語は語の途中で使うものなので照合する。
     */
    private static boolean isDictionaryBoundary(Buf b, int i) {
        char c = b.c[i];
        if (!KanaChars.isHiragana(c) || c == 'つ' || c == 'っ') {
            return true;
        }
        char prev = b.at(i - 1);
        return !KanaChars.isHiragana(prev) || DICT_PREV_PARTICLES.indexOf(prev) >= 0;
    }

    /** in[s,e) を repl に置き換える。共通の前後部分は 1 対 1 に位置を対応させる。 */
    private static void emitAligned(Buf out, Buf in, int s, int e, String repl, int extraFlags) {
        int n = e - s;
        int r = repl.length();
        int p = 0;
        while (p < n && p < r && in.c[s + p] == repl.charAt(p)) {
            p++;
        }
        int q = 0;
        while (q < n - p && q < r - p && in.c[e - 1 - q] == repl.charAt(r - 1 - q)) {
            q++;
        }
        for (int k = 0; k < r; k++) {
            int srcIndex;
            if (k < p) {
                srcIndex = in.src[s + k];
            } else if (k >= r - q) {
                srcIndex = in.src[e - (r - k)];
            } else {
                srcIndex = in.src[Math.min(s + p, e - 1)];
            }
            char ch = repl.charAt(k);
            int f = extraFlags;
            if (KanaChars.isHiragana(ch) || KanaChars.isConvertibleKatakana(ch)) {
                f |= Buf.ELIG;
            }
            out.add(ch, srcIndex, f);
        }
    }

    // ------------------------------------------------------------------
    // 4. ゐ・ゑ と ハ行転呼
    // ------------------------------------------------------------------

    private static final String HA = "はひふへほ";
    private static final String HA_TO = "わいうえお";

    /** どこにあってもハ行のまま読む語。 */
    private static final String[] KEEP_HA_ANYWHERE = {
        "ほど", "ほとんど", "やはり", "へん", "ごはん", "つるはし", "ひとり", "ちらほら", "ほとけ", "ひしひし",
    };
    /** 仮名の直後にあるとき、ハ行のまま読む語（語頭とみなす）。 */
    private static final String[] KEEP_HA_AFTER_KANA = {
        "ひと", "ふたり", "ふたつ", "ふたたび", "はじめ", "はじま", "ほんたう", "ほんの", "ほか",
        "へや", "ふう", "ほぼ", "はっきり", "はつきり", "はっと", "はつと", "はきはき", "ふり",
        "ひろ", "ひかり", "ひか", "ひのき", "ふだん", "ひら", "ひる", "ひど", "ほし", "ほく", "ひい", "ふい",
        "ふさ", "ふくら", "ふる", "ふら", "ひざ", "ひそ", "ひき", "ほの", "ひやり", "ひしめ", "ほぐ", "ほろ",
    };
    /** 「はず（筈）」の直前に来る仮名（連体形の語尾など）。「いとはず」「かまはず」は変換する。 */
    private static final String HAZU_PREV = "るくつすむぶぐただいなのうぬ";
    /** 直前がこれらの仮名なら「ほか」「ほし」でも語頭とみなさない（おほかた・とほし・なほかつ）。 */
    private static final String HO_INNER_PREV = "おとな";
    /** この仮名（ほぼ助詞として使われる）の直後のハ行は語頭とみなす（をひろげ・このほか・てほしい・にひざまづく）。 */
    private static final String HEAD_AFTER = "をのでてに";

    static Buf hagyoTenko(Buf in) {
        Buf out = new Buf(in.len);
        for (int i = 0; i < in.len; i++) {
            char raw = in.c[i];
            int f = in.flags[i];
            if ((f & Buf.LOCKED) == 0) {
                if (raw == 'ゐ' || raw == 'ゑ' || raw == 'ヰ' || raw == 'ヱ') {
                    char h = (raw == 'ゐ' || raw == 'ヰ') ? 'い' : 'え';
                    boolean kata = raw == 'ヰ' || raw == 'ヱ';
                    out.add(kata ? KanaChars.toKatakana(h) : h, in.src[i], f);
                    continue;
                }
            }
            char h = in.kana(i);
            int idx = h == '\0' ? -1 : HA.indexOf(h);
            if (idx < 0 || (f & Buf.LOCKED) != 0 || !isNonHead(in, i) || keepHa(in, i)
                    || (afterKeptParticleHa(out) && !isHaitte(in, i))
                    || (h == 'は' && isParticleHa(in, i))) {
                out.copy(in, i);
                continue;
            }
            int nf = f | Buf.FROM_HA;
            if (h == 'ふ') {
                nf |= Buf.FROM_FU;
            }
            out.addKana(HA_TO.charAt(idx), in.isKatakana(i), in.src[i], nf);
        }
        return out;
    }

    /** 語の途中（直前が漢字または対象仮名）か。 */
    static boolean isNonHead(Buf b, int i) {
        if (b.isKanjiAt(i - 1)) {
            return true;
        }
        char p = b.kana(i - 1);
        return p != '\0' && p != 'っ';
    }

    /** 「はひつて・はひった」（入って）の「ひ」か。 */
    private static boolean isHaitte(Buf b, int i) {
        char n = b.kana(i + 1);
        return b.kana(i) == 'ひ' && b.kana(i - 1) == 'は' && (n == 'つ' || n == 'っ');
    }

    /** 直前に出力した文字が、助詞として残した「は」か（それはひる → ひ は語頭）。 */
    private static boolean afterKeptParticleHa(Buf out) {
        int last = out.len - 1;
        return last >= 0 && out.kana(last) == 'は' && !out.has(last, Buf.FROM_HA);
    }

    private static boolean keepHa(Buf b, int i) {
        for (String w : KEEP_HA_ANYWHERE) {
            int k = firstHa(w);
            if (i - k >= 0 && b.kanaStartsWith(i - k, w)) {
                return true;
            }
        }
        char h = b.kana(i);
        char prev = b.kana(i - 1);
        if (h != 'は' && b.kana(i + 1) == 'っ' && !(h == 'ひ' && prev == 'は')) {
            return true; // ひっそり・ふっと・ほっと（「まはって」「はひって」は変換する）
        }
        if (prev == '\0') {
            return false;
        }
        if (HEAD_AFTER.indexOf(prev) >= 0) {
            return true;
        }
        if (b.kanaStartsWith(i, "ふと") && isHeadAfterGaMo(b, i)) {
            return true; // それがふと・彼もふと（「ちがふと」「おもふと」は変換する）
        }
        if (b.kanaStartsWith(i, "はず") && HAZU_PREV.indexOf(prev) >= 0) {
            return true; // 行くはず・ないはず
        }
        for (String w : KEEP_HA_AFTER_KANA) {
            if (b.kanaStartsWith(i, w)) {
                boolean inner = (w.equals("ほか") || w.equals("ほし") || w.equals("ほく"))
                        && HO_INNER_PREV.indexOf(prev) >= 0;
                return !inner;
            }
        }
        return false;
    }

    /** 直前が助詞らしい「が」「も」か（ちがふ・したがふ・うかがふ・あてがふ・おもふ の語尾は除く）。 */
    private static boolean isHeadAfterGaMo(Buf b, int i) {
        char p = b.kana(i - 1);
        char pp = b.kana(i - 2);
        if (p == 'が') {
            return b.isKanjiAt(i - 2) || "ちたかて".indexOf(pp) < 0;
        }
        return p == 'も' && pp != 'お';
    }

    /** 語の中で最初のハ行の文字の位置。 */
    private static int firstHa(String w) {
        for (int k = 0; k < w.length(); k++) {
            if (HA.indexOf(w.charAt(k)) >= 0) {
                return k;
            }
        }
        return 0;
    }

    /**
     * 仮名の後の「は」に続いたとき、動詞などの活用（あはれ・まはり・まはす・うはさ …）とみなす仮名。
     * ハ行・ね（みんなはね）・な（からはなれて）は助詞の後に来ることが多いので含めない。
     */
    private static final String VERB_AFTER_HA = "ずざぬれせさしすうんむばじらりるろつっく";
    /** 助詞の後の「は」でも活用とみなす仮名（いとはず・したがはず）。「霧がはれ」があるので「れ」は含めない。 */
    private static final String VERB_AFTER_PARTICLE_HA = "ずざぬせ";
    /** 助詞として使われることが多い仮名。この後の「は」は助詞か、ハ行で始まる語の頭とみなす。 */
    private static final String PARTICLES = "がをにともへや";
    /**
     * 漢字の直後の「は」の場合。「心配はない」「今日はじめて」「私はさう」のように助詞が多いので、
     * 助詞の後に来にくい活用の形だけにする（言はない・言はす などは辞書で扱う）。
     */
    private static final String VERB_AFTER_KANJI_HA = "ずざぬれせうんむばらりるろ";
    /** 漢字の直後の「は」に続く、助詞の後によく来る語。 */
    private static final String[] AFTER_PARTICLE_HA = {"むしろ", "むかし", "れい", "らく", "るす", "ろく"};
    /** 直前がこの仮名なら「は」は助詞（では・ては・のは）。 */
    private static final String PARTICLE_HA_PREV = "でのて";

    /**
     * 「は」を助詞とみなして残すか。
     *
     * <p>助詞の「は」を誤って「わ」にしても発音は変わらないが、「今日わ」のように漢字の読みを
     * 取り違えさせるおそれがあるので、漢字の直後では活用の形に限って変換する。
     */
    private static boolean isParticleHa(Buf b, int i) {
        char next = b.kana(i + 1);
        if (next == '\0') {
            return true;
        }
        boolean verbLike = !(next == 'う' && blocksLongVowel(b, i + 1));
        if (b.isKanjiAt(i - 1)) {
            if (VERB_AFTER_KANJI_HA.indexOf(next) < 0 || !verbLike) {
                return true;
            }
            for (String w : AFTER_PARTICLE_HA) {
                if (b.kanaStartsWith(i + 1, w)) {
                    return true;
                }
            }
            return false;
        }
        char prev = b.kana(i - 1);
        if (PARTICLE_HA_PREV.indexOf(prev) >= 0) {
            return true;
        }
        if (PARTICLES.indexOf(prev) >= 0 || (prev == 'ら' && b.kana(i - 2) == 'か')) {
            return !(verbLike && VERB_AFTER_PARTICLE_HA.indexOf(next) >= 0);
        }
        // あはれ・まはり などは変換し、それはいつか・あなたはわかって などは助詞として残す
        return !(verbLike && VERB_AFTER_HA.indexOf(next) >= 0);
    }

    // ------------------------------------------------------------------
    // 5. 長音（開合）と拗音
    // ------------------------------------------------------------------

    private static final String A_ROW = "あかがさざただなはばぱまやらわ";
    private static final String A_TO_O = "おこごそぞとどのほぼぽもよろお";
    private static final String E_ROW = "えけせへめれげぜべぺ";
    private static final String[] E_TO = {"よ", "きょ", "しょ", "ひょ", "みょ", "りょ", "ぎょ", "じょ", "びょ", "ぴょ"};
    private static final String I_ROW = "いきしちひみりぎじぢびぴ";
    private static final String YOUON_BASE = "きしちひみりぎじぢびぴ";

    /** この語が「う」で始まるなら、直前と長音にしない（例: 人がうまく → ×人ごうまく）。 */
    private static final String[] U_WORDS = {
        "うち", "うへ", "うえ", "うれ", "うまく", "うまい", "うまれ", "うつ", "うっ",
        "うしな", "うご", "うけ", "うみ", "うそ", "うる",
        "うを", "うば", "うかが", "うかべ", "うかび", "うかぶ", "うかん", "うかれ",
    };

    static boolean blocksLongVowel(Buf b, int uIndex) {
        for (String w : U_WORDS) {
            if (b.kanaStartsWith(uIndex, w)) {
                return true;
            }
        }
        return false;
    }

    /** i 文字目が長音化の対象となる本来の「う」か。 */
    private static boolean isOriginalU(Buf b, int i) {
        return b.kana(i) == 'う' && !b.has(i, Buf.LOCKED) && !b.has(i, Buf.FROM_FU) && !blocksLongVowel(b, i);
    }

    /**
     * 「い段＋やう」を拗音（しやう → しょう）とみなすか。
     * 漢字や仮名の直後の「きやう・りやう」などは「様（よう）」（書きやう・ありやう）とみなす。
     */
    private static boolean isYouonContext(Buf b, int i, char h) {
        if (b.isKanjiAt(i - 1)) {
            return false;
        }
        return b.kana(i - 1) == '\0' || "しちじぢ".indexOf(h) >= 0;
    }

    static Buf longVowels(Buf in) {
        Buf out = new Buf(in.len + 8);
        for (int i = 0; i < in.len; i++) {
            char h = in.kana(i);
            int f = in.flags[i];
            if (h == '\0') {
                out.copy(in, i);
                continue;
            }
            boolean kata = in.isKatakana(i);
            if ((f & Buf.LOCKED) != 0) {
                // 辞書で確定した文字の直後に本来の「う」が続く（逢は＋う → 逢おう、くちや＋う → くちょう）
                if (h == 'わ' && isOriginalU(in, i + 1)) {
                    out.addKana('お', kata, in.src[i], f);
                } else if (h == 'ゃ' && isOriginalU(in, i + 1)) {
                    out.addKana('ょ', kata, in.src[i], f);
                } else {
                    out.copy(in, i);
                }
                continue;
            }
            boolean fromHa = (f & Buf.FROM_HA) != 0;
            char n1 = in.has(i + 1, Buf.LOCKED) ? '\0' : in.kana(i + 1);

            // いらつしやる・おつしやる → いらっしゃる・おっしゃる（「つ」は促音の段で変換する）
            if (h == 'し' && n1 == 'や' && isSsha(in, i - 1)) {
                out.copy(in, i);
                out.addKana('ゃ', in.isKatakana(i + 1), in.src[i + 1], in.flags[i + 1]);
                i++;
                continue;
            }
            // ぢや → じゃ、ちやん・ちやつた → ちゃん・ちゃった
            if (h == 'ぢ' && n1 == 'や') {
                out.addKana('じ', kata, in.src[i], f);
                out.addKana('ゃ', in.isKatakana(i + 1), in.src[i + 1], in.flags[i + 1]);
                i++;
                continue;
            }
            if (h == 'ち' && n1 == 'や' && "んつっは".indexOf(in.kana(i + 2)) >= 0 && in.kana(i + 2) != '\0') {
                out.copy(in, i);
                out.addKana('ゃ', in.isKatakana(i + 1), in.src[i + 1], in.flags[i + 1]);
                i++;
                continue;
            }
            // しやう → しょう（書きやう・ありやう のような「様」は除く）
            if (!fromHa && YOUON_BASE.indexOf(h) >= 0 && n1 == 'や' && isOriginalU(in, i + 2)
                    && isYouonContext(in, i, h)) {
                out.addKana(h == 'ぢ' ? 'じ' : h, kata, in.src[i], f);
                out.addKana('ょ', in.isKatakana(i + 1), in.src[i + 1], in.flags[i + 1]);
                i++;
                continue;
            }
            if (!isOriginalU(in, i + 1)) {
                out.copy(in, i);
                continue;
            }
            if (h == 'ゃ') {
                out.addKana('ょ', kata, in.src[i], f);
                continue;
            }
            if (fromHa && h != 'わ') {
                out.copy(in, i);
                continue;
            }
            int a = A_ROW.indexOf(h);
            if (a >= 0) {
                out.addKana(A_TO_O.charAt(a), kata, in.src[i], f);
                continue;
            }
            int e = (h == 'て' || h == 'で' || h == 'ね') ? -1 : E_ROW.indexOf(h);            if (e >= 0) {
                String to = E_TO[e];
                for (int k = 0; k < to.length(); k++) {
                    out.addKana(to.charAt(k), kata, in.src[i], f);
                }
                continue;
            }
            int y = I_ROW.indexOf(h);
            if (y >= 0) {
                if (h == 'い') {
                    out.addKana('ゆ', kata, in.src[i], f);
                } else {
                    out.addKana(h == 'ぢ' ? 'じ' : h, kata, in.src[i], f);
                    out.addKana('ゅ', kata, in.src[i], f);
                }
                continue;
            }
            out.copy(in, i);
        }
        return out;
    }

    // ------------------------------------------------------------------
    // 6. 促音
    // ------------------------------------------------------------------

    private static final String[] NOT_SOKUON = {
        "つたへ", "つたは", "つたふ", "つたひ", "つたい", "つたえ", "つたわ", "つたな",
    };

    static Buf sokuon(Buf in) {
        Buf out = new Buf(in.len);
        for (int i = 0; i < in.len; i++) {
            if (in.kana(i) == 'つ' && !in.has(i, Buf.LOCKED) && isNonHead(in, i)
                    && (isSokuonContext(in, i) || isSsha(in, i))) {
                out.addKana('っ', in.isKatakana(i), in.src[i], in.flags[i]);
            } else {
                out.copy(in, i);
            }
        }
        return out;
    }

    /** i 文字目の「つ」が「おつしや・いらつしや」（「しゃ」に変換済みのものを含む）の「つ」か。 */
    static boolean isSsha(Buf b, int i) {
        char t = b.kana(i);
        if ((t != 'つ' && t != 'っ') || b.has(i, Buf.LOCKED) || "おら".indexOf(b.kana(i - 1)) < 0 || b.kana(i - 1) == '\0') {
            return false;
        }
        char y = b.kana(i + 2);
        return b.kana(i + 1) == 'し' && (y == 'や' || y == 'ゃ') && "らりるれいっつ".indexOf(b.kana(i + 3)) >= 0
                && b.kana(i + 3) != '\0';
    }

    private static boolean isSokuonContext(Buf b, int i) {
        char next = b.kana(i + 1);
        if (next == 'ぱ' || next == 'ぴ' || next == 'ぷ' || next == 'ぺ' || next == 'ぽ') {
            return true;
        }
        char prev = b.kana(i - 1);
        if (next == 'と') {
            // きつと・もつと・ずつと・そつと（漢字の後の「立つと」、ひとつと・いつと は除く）
            return prev != '\0' && "とたつい".indexOf(prev) < 0;
        }
        if (next != 'た' && next != 'て') {
            return false;
        }
        for (String w : NOT_SOKUON) {
            if (b.kanaStartsWith(i, w)) {
                return false;
            }
        }
        if (prev == 'か' && next == 'て' && isHeadForKatsute(b, i - 1)) {
            return false; // 嘗て
        }
        return true;
    }

    /** 「かつて」の「か」が語頭（文頭・記号の後・助詞の後）にあるか。 */
    private static boolean isHeadForKatsute(Buf b, int ka) {
        if (b.isKanjiAt(ka - 1)) {
            return false;
        }
        char p = b.kana(ka - 1);
        return p == '\0' || "はがもをに".indexOf(p) >= 0;
    }

    // ------------------------------------------------------------------
    // 7. 外来語のカタカナ（KatakanaMode.AUTO で対象外にしたカタカナ）
    // ------------------------------------------------------------------

    /** 促音の「ッ」の後に来るカタカナ（ベツド・バツグ・ポケツト）。 */
    private static final String SOKUON_NEXT_KATA = "カキクケコガギグゲゴサシスセソザジズゼゾタチテトダデドパピプペポバビブベボ";
    /** 拗音の小書きの「ャュョ」の前に来るカタカナ（シヤツ・ジヤム・チヨコレート・キヤラメル）。 */
    private static final String YOUON_BASE_KATA = "キシチジ";

    /**
     * 外来語を大書きの「ツ・ヤ・ユ・ヨ」で書いたもの（戦前の表記）を小書きにする。
     * 語末の「ヤ」（ロシヤ・アジヤ）や、語頭の「ツ」は変えない。
     */
    static Buf loanwords(Buf b) {
        for (int i = 1; i + 1 < b.len; i++) {
            if (b.has(i, Buf.ELIG) || b.has(i, Buf.LOCKED)) {
                continue;
            }
            char ch = b.c[i];
            char prev = b.c[i - 1];
            char next = b.c[i + 1];
            if (!isLoanKatakana(prev) || b.has(i - 1, Buf.ELIG)) {
                continue;
            }
            if (ch == 'ツ' && SOKUON_NEXT_KATA.indexOf(next) >= 0 && "ッンーツ".indexOf(prev) < 0) {
                b.c[i] = 'ッ';
            } else if ((ch == 'ヤ' || ch == 'ユ' || ch == 'ヨ')
                    && (YOUON_BASE_KATA.indexOf(prev) >= 0 || (ch == 'ユ' && prev == 'リ'))
                    && (isLoanKatakana(next) || next == 'ー')) {
                b.c[i] = ch == 'ヤ' ? 'ャ' : ch == 'ユ' ? 'ュ' : 'ョ';
            }
        }
        return b;
    }

    private static boolean isLoanKatakana(char ch) {
        return ch >= 'ァ' && ch <= 'ヺ';
    }
}
