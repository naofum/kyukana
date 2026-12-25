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

/** 変換結果と、変換後の位置から元の文字列の位置への対応。 */
public final class ConversionResult {
    private final String text;
    private final int[] sourceIndex;
    private final int sourceLength;

    ConversionResult(String text, int[] sourceIndex, int sourceLength) {
        this.text = text;
        this.sourceIndex = sourceIndex;
        this.sourceLength = sourceLength;
    }

    /** 変換後の文字列。 */
    public String text() {
        return text;
    }

    /**
     * 変換後の文字列の位置を、元の文字列の位置に変換する。
     * 末尾（text().length()）を渡すと元の文字列の長さを返す。
     */
    public int toSourceOffset(int offset) {
        if (offset < 0 || offset > text.length()) {
            throw new IndexOutOfBoundsException("offset: " + offset);
        }
        return offset == text.length() ? sourceLength : sourceIndex[offset];
    }

    /**
     * 変換後の範囲 [start, end) に対応する元の文字列の範囲 [s, e) を返す。
     * TextToSpeech の onRangeStart で受け取った範囲を、元の文のハイライトに使う用途を想定。
     */
    public int[] toSourceRange(int start, int end) {
        if (start < 0 || end > text.length() || start > end) {
            throw new IndexOutOfBoundsException("range: " + start + "-" + end);
        }
        int s = toSourceOffset(start);
        if (end == start) {
            return new int[] {s, s};
        }
        int e;
        if (end == text.length()) {
            e = sourceLength;
        } else if (sourceIndex[end] == sourceIndex[end - 1]) {
            // 元の 1 文字が複数文字に変換され、その途中で範囲が切れている
            e = sourceIndex[end - 1] + 1;
        } else {
            e = sourceIndex[end];
        }
        return new int[] {s, Math.max(s, Math.min(e, sourceLength))};
    }

    @Override
    public String toString() {
        return text;
    }
}
