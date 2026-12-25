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

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class KyuKanaConverterTest {
    private final KyuKanaConverter conv = KyuKanaConverter.getDefault();

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
        // ハ行転呼
        "思ひます|思います",
        "言ふ|言う",
        "言はない|言わない",
        "考へる|考える",
        "あはれ|あわれ",
        "もはや|もはや",
        "なほ|なお",
        "とほく|とおく",
        "やはり|やはり",
        // kkh から選んだ語・文語の「む」
        "いざ行かむ|いざ行かん",
        "言はむとする|言わんとする",
        "いはむや|いわんや",
        "神に遣はされた|神に遣わされた",
        "判りやうもない|判りようもない",
        "行くはうがよい|行くほうがよい",
        "涙があふれる|涙があふれる",
        "肩ひぢを張る|肩ひじを張る",
        "向かうへ行く|向こうへ行く",
        "さはやかな風|さわやかな風",
        // 実文（青空文庫）で見つかった誤り
        "妙子さんとおつしやる。|妙子さんとおっしゃる。",
        "いらつしやい|いらっしゃい",
        "中へはひつて|中えはいって",
        "それがふと思ひ出した|それがふと思い出した",
        "違ふと言ふ|違うと言う",
        "ちがふと|ちがうと",
        "自分ひとり|自分ひとり",
        "眼のふちがひやりとした|眼のふちがひやりとした",
        "リユツク・サツク|リュック・サック",
        "シヤツとベツド|シャツとベッド",
        "ロシヤ人|ロシヤ人",
        "コーヒー|コーヒー",
        "ツツジ|ツツジ",
        // 旧字体（mto にないものを data/kyujitai-extra.tsv で補足）
        "金貳圓|金弐円",
        "旣に|既に",
        // 助詞の「は」は残す
        "今日は雨|今日は雨",
        "これは、|これは、",
        "ではない|ではない",
        "心配はない|心配はない",
        "今日はじめて|今日はじめて",
        "あなたはわかつて|あなたはわかって",
        // 語頭のハ行は残す
        "それはひる学校で|それはひる学校で",
        "さういふふうに|そういうふうに",
        "このほゞ中ごろ|このほぼ中ごろ",
        "本をひろげ|本をひろげ",
        "ぼんやりふだんより|ぼんやりふだんより",
        "追ひつかなかつた|追いつかなかった",
        "六時がうつて|六時がうって",
        // 長音（開合）
        "降るでせう|降るでしょう",
        "さうだ|そうだ",
        "やうに|ように",
        "言はう|言おう",
        "急がう|急ごう",
        "だらう|だろう",
        "ありがたう|ありがとう",
        "嬉しう|嬉しゅう",
        // 「ふ」から来た「う」は長音にしない
        "買ふ|買う",
        "洗ふ|洗う",
        // 後ろの語が「う」で始まるときは長音にしない
        "人がうまく|人がうまく",
        // 拗音
        "しやうがない|しょうがない",
        "書きやう|書きよう",
        "ちやうど|ちょうど",
        "ぢやない|じゃない",
        "お母ちやん|お母ちゃん",
        // ゐ・ゑ
        "ゐる|いる",
        "こゑ|こえ",
        // 促音
        "言つた|言った",
        "持つて|持って",
        "やつぱり|やっぱり",
        "もつと|もっと",
        "立つと|立つと",
        "かつて|かつて",
        "わかつて|わかって",
        "向かつて|向かって",
        // 辞書
        "けふ|きょう",
        // 踊り字
        "こゝろ|こころ",
        "たゞ|ただ",
        "いよ〳〵|いよいよ",
        "しば／＼|しばしば",
        "色〳〵|色色",
        // 旧字体
        "國學|国学",
        // カタカナ
        "之ヲ行フ|之ヲ行ウ",
        "コーヒー|コーヒー",
        "ウヰスキー|ウイスキー",
    })
    void converts(String src, String expected) {
        assertEquals(expected, conv.convert(src));
    }

    @Test
    void sentence() {
        assertEquals("私はそう思いますが、彼は違うと言っていました。",
                conv.convert("私はさう思ひますが、彼は違ふと言つてゐました。"));
        assertEquals("いよいよ明日は旅立ちの日でしょう。",
                conv.convert("いよ〳〵明日は旅立ちの日でせう。"));
    }

    @Test
    void mapping() {
        String src = "降るでせう。";
        ConversionResult r = conv.convertWithMapping(src);
        assertEquals("降るでしょう。", r.text());
        assertEquals(0, r.toSourceOffset(0));
        assertEquals(3, r.toSourceOffset(3)); // し ← せ
        assertEquals(3, r.toSourceOffset(4)); // ょ ← せ
        assertEquals(4, r.toSourceOffset(5)); // う
        assertEquals(src.length(), r.toSourceOffset(r.text().length()));
        assertArrayEquals(new int[] {2, 5}, r.toSourceRange(2, 6)); // でしょう ← でせう
        assertArrayEquals(new int[] {3, 4}, r.toSourceRange(3, 4)); // し ← せ
    }

    @Test
    void mappingIterationMark() {
        ConversionResult r = conv.convertWithMapping("いよ〳〵だ");
        assertEquals("いよいよだ", r.text());
        assertArrayEquals(new int[] {2, 4}, r.toSourceRange(2, 4));
        assertEquals(4, r.toSourceOffset(4));
    }

    @Test
    void userDictionaryTakesPriority() throws Exception {
        Map<String, String> d = new HashMap<String, String>();
        d.put("さう", "さう");
        KyuKanaConverter c = KyuKanaConverter.builder().addDictionary(d).build();
        assertEquals("さうだ", c.convert("さうだ"));

        String tsv = "# comment\nあはれ\tあはれ\n";
        KyuKanaConverter c2 = KyuKanaConverter.builder()
                .addDictionary(new ByteArrayInputStream(tsv.getBytes(StandardCharsets.UTF_8)))
                .build();
        assertEquals("あはれ", c2.convert("あはれ"));
    }

    @Test
    void options() {
        KyuKanaConverter c = KyuKanaConverter.builder()
                .convertKyujitai(false)
                .expandIterationMarks(false)
                .katakanaMode(KatakanaMode.NEVER)
                .build();
        assertEquals("國", c.convert("國"));
        assertEquals("こゝろ", c.convert("こゝろ"));
        assertEquals("之ヲ行フ", c.convert("之ヲ行フ"));

        KyuKanaConverter always = KyuKanaConverter.builder().katakanaMode(KatakanaMode.ALWAYS).build();
        assertEquals("ソウダ", always.convert("サウダ"));
    }

    @Test
    void builtinDictionariesLoaded() {
        assertTrue(conv.dictionarySize() > 100);
    }

    @Test
    void emptyAndPlain() {
        assertEquals("", conv.convert(""));
        assertEquals("Hello, world!", conv.convert("Hello, world!"));
    }
}
