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

/** {@link KanaStyleDetector} が判定した仮名遣い。 */
public enum KanaStyle {
    /** 旧仮名遣い（歴史的仮名遣い）。 */
    KYUKANA,
    /** 現代仮名遣い。 */
    GENDAI,
    /** 手がかりが少ない、または両方が混ざっていて判定できない。 */
    UNKNOWN
}
