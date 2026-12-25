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

/** 評価ツールから core の内部処理を使うための入口。ライブラリーの公開 API ではない。 */
public final class ToolSupport {
    private ToolSupport() {
    }

    /** 踊り字だけを展開する（変換器と同じ規則）。 */
    public static String expandIterationMarks(String s) {
        return Rules.fromSource(s, true).toString();
    }
}
