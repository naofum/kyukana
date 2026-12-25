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

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class KanaStyleDetectorTest {

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
        "私はさう思ひますが、彼は違ふと言つてゐました。|KYUKANA",
        "いよいよ明日は旅立ちの日でせう。|KYUKANA",
        "花の咲くやうな顔をして笑ひました。|KYUKANA",
        "何うかよろしくお願ひいたします。|KYUKANA",
        "私はそう思いますが、彼は違うと言っていました。|GENDAI",
        "いよいよ明日は旅立ちの日でしょう。|GENDAI",
        "花の咲くような顔をして笑いました。|GENDAI",
        "今日は雨。|UNKNOWN",
        "東京。|UNKNOWN",
    })
    void detects(String text, KanaStyle expected) {
        assertEquals(expected, KanaStyleDetector.detect(text));
    }

    @Test
    void isKyukana() {
        assertTrue(KyuKanaConverter.isKyukana("さうでせう。"));
        assertFalse(KyuKanaConverter.isKyukana("そうでしょう。"));
        assertFalse(KyuKanaConverter.isKyukana("はい。"));
    }

    @Test
    void score() {
        KanaStyleDetector.Result r = KanaStyleDetector.score("さうでせう。そうでしょう。");
        assertEquals(7, r.kyukanaScore()); // さう 2 + でせう 3 + せう 2
        assertEquals(4, r.gendaiScore());
        assertEquals(KanaStyle.UNKNOWN, r.style());
    }
}
