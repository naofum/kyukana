# kyukana

[![](https://jitpack.io/v/naofum/kyukana.svg)](https://jitpack.io/#naofum/kyukana)

旧仮名遣い（歴史的仮名遣い）の文を、読み上げ（TTS）用に現代仮名遣いへ変換する Java ライブラリー。
形態素解析の辞書を使わず、規則と小さな例外辞書だけで変換する。JAR は約 37KB、依存ライブラリーなし。
Java 8 以上、Android で使える。

## 導入（JitPack）

```groovy
// settings.gradle
dependencyResolutionManagement {
    repositories {
        google()
        mavenCentral()
        maven { url 'https://jitpack.io' }
    }
}

// app/build.gradle
dependencies {
    implementation 'com.github.naofum:kyukana:0.1.2'
}
```

パッケージは `io.github.naofum.kyukana`。

```java
KyuKanaConverter conv = KyuKanaConverter.getDefault();
conv.convert("私はさう思ひますが、彼は違ふと言つてゐました。");
// → 私はそう思いますが、彼は違うと言っていました。
```

## 方針

- 漢字の読みは TTS に任せ、変換するのは仮名の部分だけ。漢字を語の区切りの目印に使う。
- 目的は正しい表記ではなく正しい発音。ぢ／づ、助詞の「を」はそのまま残す（TTS が正しく読む）。
  助詞の「へ」は「え」に変換するが、発音は同じなので読み上げには影響しない。
- 助詞の「は」は、漢字の直後では残す（「今日わ」のように漢字の読みを取り違えさせないため）。

## 変換の内容

| 段階 | 例 |
|---|---|
| 踊り字の展開 | こゝろ→こころ、いよ〳〵→いよいよ、しば／＼→しばしば |
| 旧字体→新字体（439 字） | 國學→国学、電燈→電灯 |
| 例外辞書（最長一致） | けふ→きょう、言はない→言わない、いざ行かむ→いざ行かん |
| ゐ・ゑ | ゐる→いる、こゑ→こえ |
| ハ行転呼 | 思ひ→思い、考へる→考える、あはれ→あわれ |
| 長音・拗音 | でせう→でしょう、さうだ→そうだ、しやう→しょう、ぢや→じゃ |
| 促音 | 言つた→言った、やつぱり→やっぱり、もつと→もっと |
| 外来語（カタカナ） | ベツド→ベッド、シヤツ→シャツ、リユツク→リュック（AUTO のとき） |

「ふ」から変わった「う」には長音の規則を適用しない（買ふ→買う。×こう）。

## API

```java
KyuKanaConverter conv = KyuKanaConverter.builder()
        .addDictionary(in)                   // 利用者の辞書（旧表記 TAB 新表記、UTF-8）。組み込みより優先
        .convertKyujitai(true)               // 旧字体→新字体（既定 true）
        .expandIterationMarks(true)          // 踊り字の展開（既定 true）
        .katakanaMode(KatakanaMode.AUTO)     // カタカナの扱い（既定 AUTO）
        .build();                            // 不変・スレッドセーフ

ConversionResult r = conv.convertWithMapping(src);
r.text();                    // 変換後の文
r.toSourceOffset(i);         // 変換後の位置 → 元の文の位置
r.toSourceRange(start, end); // 変換後の範囲 → 元の文の範囲
```

- 辞書で旧表記と新表記を同じにすると、その語を規則から保護できる。
- `KatakanaMode.AUTO` は漢字の直後に続くカタカナ（之ヲ行フ）だけを変換し、外来語（コーヒー）は対象外にする。
  カタカナ文語文には `ALWAYS` を使う。

### Android の TTS で読み上げ箇所をハイライトする例

```java
ConversionResult r = conv.convertWithMapping(original);
tts.setOnUtteranceProgressListener(new UtteranceProgressListener() {
    @Override public void onRangeStart(String id, int start, int end, int frame) {
        int[] range = r.toSourceRange(start, end);   // 元の文での範囲
        highlight(range[0], range[1]);
    }
    // onStart / onDone / onError は省略
});
tts.speak(r.text(), TextToSpeech.QUEUE_FLUSH, null, "id");
```

`TextToSpeech.getMaxSpeechInputLength()`（通常 4000 字）を超える文は、句点などで区切ってから変換・投入する。

### 旧仮名遣いかどうかの判定

現代仮名遣いの文を変換すると誤りが出る（ちがう→ちごう、しまう→しもう、おふくろ→おうくろ、という→とゆう など）。
読み上げる文が旧仮名かどうか分からないときは、作品やページなど長めの単位で判定してから変換する。

```java
KanaStyle style = KanaStyleDetector.detect(wholeText);   // KYUKANA / GENDAI / UNKNOWN
if (KyuKanaConverter.isKyukana(wholeText)) {             // KYUKANA のときだけ true
    text = conv.convert(text);
}
KanaStyleDetector.score(text);                           // 旧・新それぞれの点数
```

旧仮名にしかない形（ゐ・でせう・言ふ・思ひます・やうな）と新仮名にしかない形（でしょう・ている・ような・という・言う）を数えて判定する。
青空文庫の旧仮名版・新仮名版 99 組での結果:

| 判定の単位 | 旧仮名の文を旧と判定 | 新仮名の文を新と判定 | 逆に判定した割合 |
|---|---|---|---|
| 作品全体 | 100% | 100% | 0% |
| 冒頭 500 字 | 99% | 98% | 0%（残りは判定できない） |
| 段落（101〜200 字） | 91% | 82% | 0.1% |
| 段落（〜50 字） | 13〜48% | 8〜32% | 0.1〜0.9% |

短い文は手がかりが少なく、ほとんどが UNKNOWN になる（逆の判定はまれ）。1 文ずつではなく、文書全体か冒頭の数千字で判定するとよい。

```
gradlew :kyukana-tools:aozoraDetect   # 判定の評価（data/report/aozora-detect.txt）
```

## 構成

```
kyukana/         ライブラリー本体（Java 8、依存なし。JitPack で公開するのはこれだけ）
  src/main/resources/io/github/naofum/kyukana/
    manual-dictionary.tsv   手作業で管理する例外辞書（最優先）
    mto-exceptions.tsv      mto の辞書から生成（直接編集しない）
    kkh-selected.tsv        kkh の辞書から手作業で選んだ語（文語の「む」、mto にない語）
    kyujitai.tsv            旧字体表（mto から生成、直接編集しない）
kyukana-tools/   辞書の生成・評価ツール（Java 17）
data/mto/        mto の辞書（生データ）
data/kkh/        kkh の辞書（生データ）
data/mto-ignore.tsv  mto のうち使わない項目（誤記など）
data/report/     評価結果
```

## ビルド・テスト・辞書の再生成

```
gradlew :kyukana:test             # テスト
gradlew :kyukana:jar              # JAR の作成
gradlew :kyukana:publishToMavenLocal  # ローカルの Maven リポジトリーに公開
gradlew :kyukana-tools:run        # 辞書の再生成と評価（data/report/mto-eval.txt）
```

辞書の再生成では、mto の各項目を規則だけで変換し、正しく変換できなかった項目だけを `mto-exceptions.tsv` に入れる。
評価結果（mto の 4,731 件）: 規則のみ 70.8%、規則＋辞書 100%。

青空文庫で同じ作品の旧仮名版と新仮名版を突き合わせた文単位の評価（100 作品、`data/aozora-pairs.tsv`）:

```
gradlew :kyukana-tools:aozoraEval   # 結果は data/report/aozora-eval.txt（リポジトリーには含めない）
```

底本の違う版どうしなので、差が仮名だけの文（約 3 万文）を比べる。変換が必要な文での一致率は
厳密 82.7%、助詞の は/わ・へ/え の違いを除くと 88.7%（変換しない場合は 4.3%）。
残りには、新仮名版での送り仮名の追加など、変換とは関係ない違いも含まれる。

テキストファイルの変換と、変換箇所の集計:

```
java -cp kyukana/build/libs/kyukana-0.1.2.jar;kyukana-tools/build/classes/java/main ^
     io.github.naofum.kyukana.tools.ConvertFile 入力.txt 出力.txt
java -cp （同上） io.github.naofum.kyukana.tools.ShowChanges 入力.txt 変更一覧.txt
```

## 既知の限界

- 仮名だけで書かれた語では、語頭のハ行を語中と取り違えることがある（例: 読むひまも → 読むいまも）。
  よく使う語は規則側で保護しているが、残りは利用者の辞書で補う。
- 漢字の直後の「は」は助詞として残すため、辞書にない動詞（〇はない など）は変換されないことがある。
- 「くわ／ぐわ」（合拗音）は変換しない。

## ライセンスと出典

このライブラリーのプログラムは [Apache License 2.0](LICENSE) で公開する。

```
Copyright 2026 Naofumi Fukue
```

組み込みの辞書データの一部は、次の作品から作っており、BSD-2-Clause License に従う（[NOTICE](NOTICE)）。

例外辞書と旧字体表は [mto](https://github.com/uakms/mto)（commit 027091c）の `kana-jisyo` / `kanji-jisyo` から生成している。

> Copyright (c) 2014-2022, 奈幾乃
> BSD-2-Clause License（全文は `data/mto/LICENSE`。JAR には `META-INF/LICENSE-mto` として同梱）

`kkh-selected.tsv` は [kkh](https://github.com/okikae/kkh)（commit 8b6263b）の `kana-jisyo` から選んだ項目をもとにしている。

> Copyright (c) 2014-2026, 奈幾乃(uakms) / Copyright (c) 2024-2026, jn-njjp
> BSD-2-Clause License（全文は `data/kkh/LICENSE`。JAR には `META-INF/LICENSE-kkh` として同梱）

アプリなどでバイナリーを配布するときは、このライブラリー（Apache-2.0）と mto・kkh（BSD-2-Clause）の
著作権表示とライセンス文を、アプリのライセンス表示画面やドキュメントに含める必要がある。
JAR の `META-INF/` に `LICENSE`・`NOTICE`・`LICENSE-mto`・`LICENSE-kkh` を同梱している。
