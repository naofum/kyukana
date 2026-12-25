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

import io.github.naofum.kyukana.KyuKanaConverter;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;

/** テキストファイルを変換する。使い方: ConvertFile 入力 出力（UTF-8） */
public final class ConvertFile {
    public static void main(String[] args) throws IOException {
        if (args.length != 2) {
            System.err.println("usage: ConvertFile <input> <output>");
            System.exit(2);
        }
        Path in = Paths.get(args[0]);
        Path out = Paths.get(args[1]);
        String text = Files.readString(in, StandardCharsets.UTF_8);
        long t0 = System.nanoTime();
        KyuKanaConverter conv = KyuKanaConverter.getDefault();
        long t1 = System.nanoTime();
        String result = conv.convert(text);
        long t2 = System.nanoTime();
        Files.writeString(out, result, StandardCharsets.UTF_8);
        System.out.printf("init %.1f ms, convert %.1f ms (%d chars)%n", (t1 - t0) / 1e6, (t2 - t1) / 1e6, text.length());
    }
}
