/*
 *  DisjunctiveNormalForm.java Copyright (C) 2024 Daniel H. Huson
 *
 *  (Some files contain contributions from other authors, who are then mentioned separately.)
 *
 *  This program is free software: you can redistribute it and/or modify
 *  it under the terms of the GNU General Public License as published by
 *  the Free Software Foundation, either version 3 of the License, or
 *  (at your option) any later version.
 *
 *  This program is distributed in the hope that it will be useful,
 *  but WITHOUT ANY WARRANTY; without even the implied warranty of
 *  MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 *  GNU General Public License for more details.
 *
 *  You should have received a copy of the GNU General Public License
 *  along with this program.  If not, see <http://www.gnu.org/licenses/>.
 */

package catrenet.model;

import jloda.util.StringUtils;

import java.util.*;

/**
 * computes the disjunctive normal form of a catalyst expression.
 * <p>
 * Grammar, in which & (and) binds more tightly than , (or):
 * <pre>
 *   expression := term (',' term)*
 *   term       := factor ('&' factor)*
 *   factor     := name | '(' expression ')'
 * </pre>
 * Daniel Huson, 2019, parser rewritten 11.2026
 */
public class DisjunctiveNormalForm {
    /**
     * computes the disjunctive normal form
     *
     * @param expression catalyst expression, alternatives separated by commas or white space
     * @return comma-separated list of conjunctions, each a list of names separated by &
     * @throws IllegalArgumentException if the expression is malformed
     */
    public static String compute(String expression) {
        final var text = expression.trim().replaceAll("\\s+", ",");
        if (text.isEmpty())
            return "";
        final var parser = new Parser(text);
        final var conjunctions = parser.parseExpression();
        if (parser.pos < text.length())
            throw new IllegalArgumentException("unexpected '" + text.charAt(parser.pos) + "' at position " + (parser.pos + 1) + " of '" + text + "'");
        final var result = new TreeSet<String>();
        for (var conjunction : conjunctions)
            result.add(String.join("&", conjunction));
		return StringUtils.toString(result, ",");
    }

    private static class Parser {
        private final String text;
        private int pos = 0;

        Parser(String text) {
            this.text = text;
        }

        /**
         * expression := term (',' term)*
         */
        List<Set<String>> parseExpression() {
            final var result = new ArrayList<>(parseTerm());
            while (pos < text.length() && text.charAt(pos) == ',') {
                pos++;
                result.addAll(parseTerm());
            }
            return result;
        }

        /**
         * term := factor ('&' factor)*
         */
        private List<Set<String>> parseTerm() {
            var result = parseFactor();
            while (pos < text.length() && text.charAt(pos) == '&') {
                pos++;
                final var right = parseFactor();
                final var product = new ArrayList<Set<String>>();
                for (var a : result) {
                    for (var b : right) {
                        final var conjunction = new LinkedHashSet<>(a);
                        conjunction.addAll(b);
                        product.add(conjunction);
                    }
                }
                result = product;
            }
            return result;
        }

        /**
         * factor := name | '(' expression ')'
         */
        private List<Set<String>> parseFactor() {
            if (pos < text.length() && text.charAt(pos) == '(') {
                pos++;
                final var result = parseExpression();
                if (pos >= text.length() || text.charAt(pos) != ')')
                    throw new IllegalArgumentException("missing ')' in '" + text + "'");
                pos++;
                return result;
            }
            final var start = pos;
            while (pos < text.length() && ",&()".indexOf(text.charAt(pos)) == -1)
                pos++;
            if (pos == start)
                throw new IllegalArgumentException("name expected at position " + (pos + 1) + " of '" + text + "'");
            final var result = new ArrayList<Set<String>>();
            result.add(new LinkedHashSet<>(List.of(text.substring(start, pos))));
            return result;
        }
    }

    public static void main(String[] args) {
        final String expression = "(A,B)&(C,D)";

        System.err.println(expression + " -> " + compute(expression));
    }
}
