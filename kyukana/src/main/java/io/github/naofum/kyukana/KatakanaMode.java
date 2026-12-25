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

/** カタカナを規則の対象にするかどうか。 */
public enum KatakanaMode {
    /** 漢字の直後に続くカタカナだけを対象にする（例:「之ヲ行フ」）。外来語は対象外。 */
    AUTO,
    /** すべてのカタカナを対象にする（カタカナ文語文など）。 */
    ALWAYS,
    /** カタカナは対象にしない。 */
    NEVER
}
