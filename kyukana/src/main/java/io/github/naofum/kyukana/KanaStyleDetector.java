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

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 文が旧仮名遣いか現代仮名遣いかを判定する。
 *
 * <p>どちらか一方の仮名遣いにしか現れない形（旧: ゐ・でせう・言ふ・思ひます・やうな、
 * 新: でしょう・ている・ような・という・言う）を数え、点数の多いほうに判定する。
 * 手がかりが少ない短い文や、両方が同じくらい混ざった文は {@link KanaStyle#UNKNOWN} になる。
 *
 * <pre>{@code
 * KanaStyleDetector.detect("私はさう思ひます。");        // KYUKANA
 * KanaStyleDetector.detect("私はそう思います。");        // GENDAI
 * KanaStyleDetector.detect("今日は雨。");               // UNKNOWN
 * }</pre>
 */
public final class KanaStyleDetector {
    private static final String HAN = "[\\u3400-\\u9FFF\\uF900-\\uFAFF々〆]";

    private static final Marker[] OLD = {
        new Marker("[ゐゑヰヱ]", 3),
        new Marker("(?:でせう|ませう|でしやう|ましやう)", 3),
        new Marker("(?:やう|さう|せう)", 2),
        new Marker("いふ(?=[。、」とのにがかもよねぞべや]|$)", 2),
        new Marker("(?<=" + HAN + ")ふ(?=[。、」とのにがかもよねぞべや]|$)", 2),
        new Marker("(?<=" + HAN + ")ひ(?=[まてたしなにのもはがをい、。」])", 2),
        new Marker("(?<=" + HAN + ")へ(?=[るれろてばず])", 2),
        new Marker("(?<=[思言云違使買会逢笑歌払失従迷伴争])は(?=[ないずれせぬう])", 2),
        new Marker("(?<=" + HAN + ")つ(?=て|た[。、」らりのがはも])", 1),
        new Marker("ぢや", 1),
    };

    private static final Marker[] NEW = {
        new Marker("(?:でしょう|ましょう)", 3),
        new Marker("て(?=い(?:[るまなれろ]|た(?![だゞ])))", 2),
        new Marker("よう(?=[なにだで])", 2),
        new Marker("という", 2),
        // 何う（どう）・有難う・向う は旧仮名の文にも現れるので除く
        new Marker("(?<=" + HAN + ")(?<![何難有向然斯如])う(?=[。、」とのにがかもよねぞ]|$)", 2),
        new Marker("(?<=" + HAN + ")い(?=ま[すしせ])", 2),
        new Marker("(?:そう|こう)(?=[だでしなにいすか。、])", 1),
    };

    private KanaStyleDetector() {
    }

    /** 判定結果と、その根拠になった点数。 */
    public static final class Result {
        private final int kyukanaScore;
        private final int gendaiScore;

        Result(int kyukanaScore, int gendaiScore) {
            this.kyukanaScore = kyukanaScore;
            this.gendaiScore = gendaiScore;
        }

        /** 旧仮名遣いらしさの点数。 */
        public int kyukanaScore() {
            return kyukanaScore;
        }

        /** 現代仮名遣いらしさの点数。 */
        public int gendaiScore() {
            return gendaiScore;
        }

        /** 判定した仮名遣い。点数が 2 以上で、もう一方の 2 倍以上あれば、そちらに判定する。 */
        public KanaStyle style() {
            if (kyukanaScore >= 2 && kyukanaScore >= 2 * gendaiScore) {
                return KanaStyle.KYUKANA;
            }
            if (gendaiScore >= 2 && gendaiScore >= 2 * kyukanaScore) {
                return KanaStyle.GENDAI;
            }
            return KanaStyle.UNKNOWN;
        }

        @Override
        public String toString() {
            return style() + "(旧 " + kyukanaScore + " / 新 " + gendaiScore + ")";
        }
    }

    /** 点数を数える。 */
    public static Result score(CharSequence text) {
        if (text == null) {
            throw new NullPointerException("text");
        }
        return new Result(count(OLD, text), count(NEW, text));
    }

    /** 仮名遣いを判定する。 */
    public static KanaStyle detect(CharSequence text) {
        return score(text).style();
    }

    /** 旧仮名遣いと判定できるか。判定できない（UNKNOWN）ときは false。 */
    public static boolean isKyukana(CharSequence text) {
        return detect(text) == KanaStyle.KYUKANA;
    }

    private static int count(Marker[] markers, CharSequence text) {
        int sum = 0;
        for (Marker m : markers) {
            Matcher mt = m.pattern.matcher(text);
            while (mt.find()) {
                sum += m.weight;
            }
        }
        return sum;
    }

    private static final class Marker {
        final Pattern pattern;
        final int weight;

        Marker(String regex, int weight) {
            this.pattern = Pattern.compile(regex);
            this.weight = weight;
        }
    }
}
