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

import java.util.HashMap;
import java.util.Map;

/** 最長一致用のトライ木。 */
final class Trie {
    private static final class Node {
        final Map<Character, Node> next = new HashMap<Character, Node>(4);
        String value;
    }

    private final Node root = new Node();
    private int size;

    /** 既に登録済みのキーは上書きしない（先に登録したものが優先）。 */
    void put(String key, String value) {
        if (key.isEmpty()) {
            return;
        }
        Node n = root;
        for (int i = 0; i < key.length(); i++) {
            Character ch = key.charAt(i);
            Node child = n.next.get(ch);
            if (child == null) {
                child = new Node();
                n.next.put(ch, child);
            }
            n = child;
        }
        if (n.value == null) {
            n.value = value;
            size++;
        }
    }

    int size() {
        return size;
    }

    /**
     * buf の start 文字目から最長一致を探す。
     *
     * @return 一致した長さ。なければ 0。値は out[0] に入る。
     */
    int longestMatch(Buf buf, int start, String[] out) {
        Node n = root;
        int best = 0;
        for (int i = start; i < buf.len; i++) {
            n = n.next.get(buf.c[i]);
            if (n == null) {
                break;
            }
            if (n.value != null) {
                best = i - start + 1;
                out[0] = n.value;
            }
        }
        return best;
    }
}
