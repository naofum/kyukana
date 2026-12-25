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

package io.github.naofum.kyukana.tools;

import io.github.naofum.kyukana.ConversionResult;
import io.github.naofum.kyukana.KyuKanaConverter;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 変換で書き換わった箇所を前後の文脈つきで集計する。
 * 使い方: ShowChanges 入力 出力（UTF-8）
 */
public final class ShowChanges {
    public static void main(String[] args) throws IOException {
        String text = Files.readString(Paths.get(args[0]), StandardCharsets.UTF_8);
        KyuKanaConverter conv = KyuKanaConverter.getDefault();
        Map<String, Integer> counts = new LinkedHashMap<>();
        for (String line : text.split("\n")) {
            ConversionResult r = conv.convertWithMapping(line);
            for (String c : changes(line, r)) {
                counts.merge(c, 1, Integer::sum);
            }
        }
        List<Map.Entry<String, Integer>> list = new ArrayList<>(counts.entrySet());
        list.sort((a, b) -> b.getValue() - a.getValue());
        StringBuilder sb = new StringBuilder();
        for (Map.Entry<String, Integer> e : list) {
            sb.append(e.getValue()).append('\t').append(e.getKey()).append('\n');
        }
        Files.writeString(Paths.get(args[1]), sb.toString(), StandardCharsets.UTF_8);
        System.out.println(list.size() + " 種類の変更");
    }

    /** 書き換わった箇所を「前文脈【旧→新】後文脈」の形で返す。 */
    static List<String> changes(String src, ConversionResult r) {
        String out = r.text();
        List<String> res = new ArrayList<>();
        int i = 0;
        while (i < out.length()) {
            int s = r.toSourceOffset(i);
            if (s < src.length() && out.charAt(i) == src.charAt(s) && r.toSourceOffset(i + 1) == s + 1) {
                i++;
                continue;
            }
            int j = i + 1;
            while (j < out.length()) {
                int sj = r.toSourceOffset(j);
                boolean same = sj < src.length() && out.charAt(j) == src.charAt(sj)
                        && r.toSourceOffset(j + 1) == sj + 1 && sj >= r.toSourceOffset(j - 1) + 1;
                if (same) {
                    break;
                }
                j++;
            }
            int[] range = r.toSourceRange(i, j);
            String before = src.substring(Math.max(0, range[0] - 3), range[0]);
            String after = src.substring(range[1], Math.min(src.length(), range[1] + 3));
            res.add(before + "【" + src.substring(range[0], range[1]) + "→" + out.substring(i, j) + "】" + after);
            i = j;
        }
        return res;
    }
}
