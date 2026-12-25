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

/** 文字種の判定と、ひらがな・カタカナの相互変換。 */
final class KanaChars {
    private KanaChars() {
    }

    static boolean isHiragana(char c) {
        return c >= '\u3041' && c <= '\u3096';
    }

    /** ひらがなへ写像できるカタカナ（ヵ・ヶ・ヷ〜ヺは除く）。 */
    static boolean isConvertibleKatakana(char c) {
        return c >= '\u30A1' && c <= '\u30F4';
    }

    static char toHiragana(char c) {
        return isConvertibleKatakana(c) ? (char) (c - 0x60) : c;
    }

    static char toKatakana(char c) {
        return (c >= '\u3041' && c <= '\u3094') ? (char) (c + 0x60) : c;
    }

    static boolean isKanji(char c) {
        return (c >= '\u4E00' && c <= '\u9FFF')
                || (c >= '\u3400' && c <= '\u4DBF')
                || (c >= '\uF900' && c <= '\uFAFF')
                || c == '\u3005' // 々
                || c == '\u3006' // 〆
                || c == '\u3007' // 〇
                || c == '\u303B' // 〻
                || Character.isSurrogate(c); // 拡張漢字（CJK 拡張 B 以降）を想定
    }

    static boolean isKanji(int cp) {
        if (cp > 0xFFFF) {
            return cp >= 0x20000 && cp <= 0x3FFFF;
        }
        return isKanji((char) cp);
    }

    private static final String UNVOICED = "かきくけこさしすせそたちつてとはひふへほ";
    private static final String VOICED = "がぎぐげござじずぜぞだぢづでどばびぶべぼ";

    /** ひらがなの濁音化（できなければそのまま）。 */
    static char voice(char c) {
        int i = UNVOICED.indexOf(c);
        if (i >= 0) {
            return VOICED.charAt(i);
        }
        if (c == 'う') {
            return 'ゔ';
        }
        return c;
    }

    /** ひらがなの清音化（できなければそのまま）。 */
    static char unvoice(char c) {
        int i = VOICED.indexOf(c);
        if (i >= 0) {
            return UNVOICED.charAt(i);
        }
        if (c == 'ゔ') {
            return 'う';
        }
        return c;
    }
}
