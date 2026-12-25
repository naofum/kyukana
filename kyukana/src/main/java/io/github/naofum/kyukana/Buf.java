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

/**
 * 変換途中の文字列。各文字について、元の文字列での位置とフラグを保持する。
 */
final class Buf {
    /** 規則の適用対象になる仮名（ひらがな、または対象と判定されたカタカナ）。 */
    static final int ELIG = 1;
    /** ハ行転呼で生じた文字。 */
    static final int FROM_HA = 1 << 1;
    /** 「ふ」から生じた「う」。 */
    static final int FROM_FU = 1 << 2;
    /** 辞書で確定した文字。以後の規則を適用しない。 */
    static final int LOCKED = 1 << 3;

    char[] c;
    int[] src;
    int[] flags;
    int len;

    Buf(int capacity) {
        int cap = Math.max(16, capacity);
        c = new char[cap];
        src = new int[cap];
        flags = new int[cap];
    }

    void add(char ch, int srcIndex, int f) {
        if (len == c.length) {
            int cap = len * 2;
            c = java.util.Arrays.copyOf(c, cap);
            src = java.util.Arrays.copyOf(src, cap);
            flags = java.util.Arrays.copyOf(flags, cap);
        }
        c[len] = ch;
        src[len] = srcIndex;
        flags[len] = f;
        len++;
    }

    /** 入力の i 文字目をそのまま写す。 */
    void copy(Buf in, int i) {
        add(in.c[i], in.src[i], in.flags[i]);
    }

    /**
     * 仮名を追加する。kata が真ならカタカナにして追加する。
     * h はひらがなで渡す。
     */
    void addKana(char h, boolean kata, int srcIndex, int f) {
        add(kata ? KanaChars.toKatakana(h) : h, srcIndex, f | ELIG);
    }

    char at(int i) {
        return (i >= 0 && i < len) ? c[i] : '\0';
    }

    boolean has(int i, int flag) {
        return i >= 0 && i < len && (flags[i] & flag) != 0;
    }

    /** 規則の対象となる仮名ならひらがなにして返す。そうでなければ '\0'。 */
    char kana(int i) {
        if (i < 0 || i >= len || (flags[i] & ELIG) == 0) {
            return '\0';
        }
        return KanaChars.toHiragana(c[i]);
    }

    boolean isKatakana(int i) {
        return i >= 0 && i < len && KanaChars.isConvertibleKatakana(c[i]);
    }

    boolean isKanjiAt(int i) {
        return i >= 0 && i < len && KanaChars.isKanji(c[i]);
    }

    /** i 文字目から、対象仮名（ひらがな化）が word と一致するか。 */
    boolean kanaStartsWith(int i, String word) {
        if (i + word.length() > len) {
            return false;
        }
        for (int k = 0; k < word.length(); k++) {
            if (kana(i + k) != word.charAt(k)) {
                return false;
            }
        }
        return true;
    }

    @Override
    public String toString() {
        return new String(c, 0, len);
    }
}
