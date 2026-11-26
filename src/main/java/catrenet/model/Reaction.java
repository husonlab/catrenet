/*
 *  Reaction.java Copyright (C) 2024 Daniel H. Huson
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

import jloda.fx.window.NotificationManager;
import jloda.util.NumberUtils;
import jloda.util.StringUtils;

import java.io.IOException;
import java.util.*;
import java.util.function.BiConsumer;
import java.util.stream.Collectors;

import static catrenet.io.ModelIO.FORMAL_FOOD;

/**
 * a reaction
 * Daniel Huson, 6.2019
 */
public class Reaction implements Comparable<Reaction> {
    public enum Direction {forward, reverse, both}

    private static boolean warnedAboutSuppressingCoefficients = false;

    private final String name;

    private final Set<MoleculeType> reactants = new TreeSet<>();
    private final Set<MoleculeType> products = new TreeSet<>();
    private String catalysts = "";
    private final Set<MoleculeType> inhibitions = new TreeSet<>();

    private final Map<MoleculeType, Integer> reactantCoefficient = new HashMap<>();
    private final Map<MoleculeType, Integer> productCoefficient = new HashMap<>();

    private Direction direction = Direction.forward;

    // the catalysts as a list of alternatives, each of which is a set of molecules that must all be present. This is
    // computed from the catalysts when first needed, because the algorithms ask for it for every reaction, over and over
    private volatile List<Set<MoleculeType>> catalystAlternatives;

    /**
     * constructor
     *
	 */
    public Reaction(String name) {
        this.name = name;
    }

    /**
     * copy constructor
     *
	 */
    public Reaction(Reaction src) {
        this(src.getName());
        reactants.addAll(src.getReactants());
        products.addAll(src.getProducts());
        catalysts = src.getCatalysts();
        inhibitions.addAll(src.getInhibitions());
        direction = src.getDirection();
        reactantCoefficient.putAll(src.reactantCoefficient);
        productCoefficient.putAll(src.productCoefficient);
    }


    /**
     * copy constructor
     *
	 */
    public Reaction(String name, Reaction src) {
        this(name);
        reactants.addAll(src.getReactants());
        products.addAll(src.getProducts());
        catalysts = src.getCatalysts();
        inhibitions.addAll(src.getInhibitions());
        direction = src.getDirection();
        reactantCoefficient.putAll(src.reactantCoefficient);
        productCoefficient.putAll(src.productCoefficient);
    }


    /**
     * can this reaction run on the given molecules, that is, are all its reactants (in the given direction) and at
     * least one of its catalysts present? Inhibitions are ignored
     */
    public boolean isCatalyzedAndHasAllReactants(Collection<MoleculeType> molecules, Direction direction) {
        return (((direction == Direction.forward || direction == Direction.both) && molecules.containsAll(getReactants()))
                || ((direction == Direction.reverse || direction == Direction.both) && molecules.containsAll(getProducts())))
               && (getCatalysts().length() == 0 || getCatalystAlternatives().stream().anyMatch(molecules::containsAll));
    }

    public boolean isCatalyzedAndUninhibitedAndHasAllReactants(Collection<MoleculeType> food, Direction direction) {
        return isCatalyzedAndHasAllReactants(food, direction)
               && (getInhibitions().size() == 0 || getInhibitions().stream().noneMatch(food::contains));
    }

    public boolean isCatalyzedAndUninhibitedAndHasAllReactants(Collection<MoleculeType> foodForReactants, Collection<MoleculeType> foodForCatalysts, Collection<MoleculeType> foodForInhibitors, Direction direction) {
        return (((direction == Direction.forward || direction == Direction.both) && foodForReactants.containsAll(getReactants()))
                || ((direction == Direction.reverse || direction == Direction.both) && foodForReactants.containsAll(getProducts())))
               && (getCatalysts().length() == 0 || getCatalystAlternatives().stream().anyMatch(foodForCatalysts::containsAll))
               && (getInhibitions().size() == 0 || getInhibitions().stream().noneMatch(foodForInhibitors::contains));
    }

    public boolean isHasAllReactants(Collection<MoleculeType> food, Direction direction) {
        return (((direction == Direction.forward || direction == Direction.both) && food.containsAll(getReactants()))
                || ((direction == Direction.reverse || direction == Direction.both) && food.containsAll(getProducts())));
    }

    public Set<MoleculeType> getInhibitions() {
        return inhibitions;
    }

    public Direction getDirection() {
        return direction;
    }

    public void setDirection(Direction direction) {
        this.direction = direction;
    }

    /**
     * parses a reaction
     * ReactionNotation:
     * name tab: [coefficient] reactant ... '[' catalyst ...']'  ['{' inhibitor ... '}'] -> [coefficient] product ...
     * or
     * name tab: [coefficient] reactant ... '[' catalyst ... ']'  ['{' inhibitor ... '}'] <- [coefficient] product ...
     * or
     * name tab: [coefficient] reactant ... '[' catalyst ... ']' ['{' inhibitor ... '}'] <-> [coefficient] product ...
     * <p>
     * Reactants can be separated by white space or +
     * Products can be separated by white space or +
     * A + at the end of a name belongs to the name, as in H+, so write 'NAD+ + H+'
     * Catalysts can be separated by white space or , (for or), or all can be separated by & (for 'and')
     *
     * @return the reaction
	 */
	public static Reaction parse(String line, final Set<Reaction> auxReactions, boolean tabbedFormat) throws IOException {
		line = line.replaceAll("->", "=>").replaceAll("<-", "<=");

        if (tabbedFormat) { // name <tab>  a+b -> c [<tab> catalysts [<tab> inhibitors]]
			final String[] tokens = StringUtils.trimAll(StringUtils.split(line, '\t'));
            if (tokens.length >= 2 && tokens.length <= 4 && !tokens[0].contains(":") && !tokens[1].contains("[")) {

                int arrowStart = tokens[1].indexOf("<=");
                if (arrowStart == -1)
                    arrowStart = tokens[1].indexOf("=>");

                if (arrowStart != -1) {
                    // a missing or empty catalyst column means that the reaction needs no catalyst
                    final var catalystPart = (tokens.length >= 3 && !tokens[2].isBlank() ? " [" + tokens[2] + "]" : "");
                    final var inhibitorPart = (tokens.length == 4 && !tokens[3].isBlank() ? " {" + tokens[3] + "}" : "");
                    line = tokens[0] + ": " + tokens[1].substring(0, arrowStart) + catalystPart + inhibitorPart + " " + tokens[1].substring(arrowStart);
                }
            }
        }

        final var colonPos = line.indexOf(':');
        if (colonPos == -1)
            throw new IOException("Can't parse reaction: " + line);

        final var openSquareBracket = line.indexOf('[');
        if (openSquareBracket != -1 && openSquareBracket < colonPos)
            throw new IOException("Can't parse reaction: " + line);

        final var closeSquareBracket = line.indexOf(']');

        if ((openSquareBracket == -1 && closeSquareBracket != -1) || (openSquareBracket != -1 && closeSquareBracket < openSquareBracket))
            throw new IOException("Can't parse reaction: " + line);

        final var openCurlyBracket = line.indexOf("{");
        final var closeCurlyBracket = line.indexOf("}");

        final int startArrow;
        final int endArrow;

        final Reaction.Direction direction;
        {
            if (line.indexOf("<=>") > 0) {
                direction = Direction.both;
                startArrow = line.indexOf("<=>");
                endArrow = startArrow + 2;
            } else if (line.indexOf("=>") > 0) {
                direction = Direction.forward;
                startArrow = line.indexOf("=>");
                endArrow = startArrow + 1;
            } else if (line.indexOf("<=") > 0) {
                direction = Direction.reverse;
                startArrow = line.indexOf("<=");
                endArrow = startArrow + 1;
            } else
                throw new IOException("Can't parse reaction: " + line);
        }

        final var reactionName = line.substring(0, colonPos).trim();

        if (openSquareBracket > startArrow || closeSquareBracket > startArrow || openCurlyBracket > startArrow || closeCurlyBracket > startArrow)
            throw new IOException("Can't parse reaction, catalysts and inhibitors must be given before the arrow: " + line);

        // the reactants end where the catalysts, the inhibitors or the arrow begin, whichever comes first
        var endOfReactants = startArrow;
        if (openSquareBracket != -1)
            endOfReactants = Math.min(endOfReactants, openSquareBracket);
        if (openCurlyBracket != -1)
            endOfReactants = Math.min(endOfReactants, openCurlyBracket);
        final var reactants = splitTerms(line.substring(colonPos + 1, endOfReactants));

        final var catalystsAsWritten = (openSquareBracket == -1 ? "" : line.substring(openSquareBracket + 1, closeSquareBracket).trim()
                .replaceAll("\\|", ",")
                .replaceAll("\\*", "&")
                .replaceAll("\\(\\s+", "(") // white space just inside parentheses is dropped,
                .replaceAll("\\s+\\)", ")") // white space outside of them separates alternatives
                .replaceAll("\\s*&\\s*", "&")
                .replaceAll("\\s*,\\s*", ",")
                .replaceAll("\\s+", ","));
        // no catalysts and empty brackets both mean that no catalyst is needed, which is represented by the formal food
        final var catalysts = (catalystsAsWritten.isEmpty() ? FORMAL_FOOD.getName() : catalystsAsWritten);
        try {
            DisjunctiveNormalForm.compute(catalysts); // report a malformed catalyst expression now, rather than when it is used
        } catch (IllegalArgumentException ex) {
            throw new IOException("Can't parse catalysts of reaction '" + reactionName + "': " + ex.getMessage());
        }

        final String[] inhibitors;
        if (openCurlyBracket != -1 && closeCurlyBracket != -1) {
            final var inhibitorsString = line.substring(openCurlyBracket + 1, closeCurlyBracket).trim().replaceAll(",", " ");
			inhibitors = nonEmpty(StringUtils.trimAll(inhibitorsString.split("\\s+")));
        } else if ((openCurlyBracket >= 0) != (closeCurlyBracket >= 0))
            throw new IOException("Can't parse reaction: " + line);
        else
            inhibitors = new String[0];

        final var productsString = line.substring(endArrow + 1).trim();
        if (productsString.contains("=>") || productsString.contains("<="))
            throw new IOException("Can't parse reaction, more than one arrow: " + line);
        final var products = splitTerms(productsString);

        final var reaction = new Reaction(reactionName);

        addMolecules(reactants, "reactant", reaction.getReactants(), reaction::setReactantCoefficient);
        addMolecules(products, "product", reaction.getProducts(), reaction::setProductCoefficient);
        reaction.setCatalysts(catalysts);
        reaction.getInhibitions().addAll(MoleculeType.valuesOf(inhibitors));
        reaction.setDirection(direction);
        return reaction;
    }


    /**
     * adds the reactants or products of a reaction, given as terms. A whole number is taken to be the coefficient of
     * the name that follows it in the same term, as in '2 a + b'. A number that is not followed by a name, as in
     * '1 + a' or 'a + 2', is the name of a molecule, and so are all numbers, if there is nothing but numbers
     *
     * @param terms          the terms, see splitTerms()
     * @param what           'reactant' or 'product', for error messages
     * @param molecules      the molecules are added to this set
     * @param setCoefficient is given each molecule that has a coefficient
     */
    private static void addMolecules(List<List<String>> terms, String what, Set<MoleculeType> molecules, BiConsumer<MoleculeType, Integer> setCoefficient) throws IOException {
        final var allTokens = terms.stream().flatMap(Collection::stream).toList();
        if (allTokens.stream().allMatch(NumberUtils::isDouble)) { // all tokens look like numbers, don't allow coefficients
            molecules.addAll(MoleculeType.valuesOf(allTokens.toArray(new String[0])));
            return;
        }
        for (var term : terms) {
            var coefficient = -1;
            for (var i = 0; i < term.size(); i++) {
                final var token = term.get(i);
                if (NumberUtils.isInteger(token) && i < term.size() - 1) { // a number that is followed by another token
                    if (coefficient == -1)
                        coefficient = NumberUtils.parseInt(token);
                    else
                        throw new IOException("Can't distinguish between coefficients and " + what + " names : " + StringUtils.toString(allTokens, " "));
                } else {
                    if (coefficient == -1 || coefficient > 0)
                        molecules.add(MoleculeType.valueOf(token));
                    if (coefficient > 0) {
                        setCoefficient.accept(MoleculeType.valueOf(token), coefficient);
                        if (!warnedAboutSuppressingCoefficients) {
                            NotificationManager.showWarning("Coefficients found in reactions, ignored");
                            warnedAboutSuppressingCoefficients = true;
                        }
                    }
                    coefficient = -1;
                }
            }
        }
    }

    /**
     * splits a list of reactants or products into its names and coefficients. These are separated by white space
     * or by '+'. A '+' at the end of a name, that is, one that is followed by white space or by the end of the list,
     * belongs to the name, as in H+, NAD+ or Ca++. So 'NAD+ + H+' lists the two molecules NAD+ and H+, whereas
     * 'a+b' and 'a + b' both list a and b
     *
     * @param text the list, as written
     * @return the names and coefficients
     */
    public static String[] splitMolecules(String text) {
        return splitTerms(text).stream().flatMap(Collection::stream).toArray(String[]::new);
    }

    /**
     * splits a list of reactants or products into its terms, which are separated by '+'. A term consists of names and
     * coefficients that are separated by white space, such as '2 a' or 'a b'. See splitMolecules() for the '+' at
     * the end of a name
     *
     * @param text the list, as written
     * @return the terms, each a list of names and coefficients
     */
    public static List<List<String>> splitTerms(String text) {
        final var terms = new ArrayList<List<String>>();
        var term = new ArrayList<String>();
        for (var word : text.trim().split("\\s+")) {
            var end = word.length();
            while (end > 0 && word.charAt(end - 1) == '+')
                end--;
            if (end == 0) { // the word consists of '+' only, or is empty: it separates two terms
                if (!term.isEmpty()) {
                    terms.add(term);
                    term = new ArrayList<>();
                }
            } else {
                final var parts = word.substring(0, end).split("\\+");
                for (var i = 0; i < parts.length; i++) {
                    if (i > 0 && !term.isEmpty()) { // a '+' inside the word separates two terms
                        terms.add(term);
                        term = new ArrayList<>();
                    }
                    if (!parts[i].isEmpty())
                        term.add(i == parts.length - 1 ? parts[i] + word.substring(end) : parts[i]);
                }
            }
        }
        if (!term.isEmpty())
            terms.add(term);
        return terms;
    }

    /**
     * removes empty strings, which arise when a part of a reaction is left empty
     */
    private static String[] nonEmpty(String[] tokens) {
        return Arrays.stream(tokens).filter(s -> !s.isEmpty()).toArray(String[]::new);
    }

    /**
     * reactions are ordered by name. Within a reaction system names are unique, the reader rejects a second reaction
     * with the same name. A sorted set must not be given two different reactions with the same name, such as a
     * reaction and a modified copy of it: it would keep only one of them
     */
    @Override
    public int compareTo(Reaction that) {
        return this.getName().compareTo(that.getName());
    }

    public String toString() {
        return getName();
    }

    /**
     * get the name
     *
     * @return name
     */
    public String getName() {
        return name;
    }

    public Set<MoleculeType> getReactants() {
        return reactants;
    }

    public Set<MoleculeType> getProducts() {
        return products;
    }

    public String getCatalysts() {
        return catalysts;
    }

    public void setCatalysts(String catalysts) {
        this.catalysts = (catalysts != null ? catalysts : "");
        catalystAlternatives = null;
    }

    /**
     * gets the catalysts as a list of alternatives. A reaction is catalyzed, if all molecules of one alternative are present
     */
    private List<Set<MoleculeType>> getCatalystAlternatives() {
        var alternatives = catalystAlternatives;
        if (alternatives == null) {
            alternatives = new ArrayList<>();
            for (var part : DisjunctiveNormalForm.compute(getCatalysts()).split(",")) {
                alternatives.add(new HashSet<>(MoleculeType.valuesOf(part.split("&"))));
            }
            catalystAlternatives = alternatives;
        }
        return alternatives;
    }

    public Set<MoleculeType> getCatalystConjunctions() {
        final var set = new TreeSet<MoleculeType>();
        final var dnf = DisjunctiveNormalForm.compute(getCatalysts());
        for (var part : dnf.split(",")) {
            set.add(MoleculeType.valueOf(part));
        }
        return set;
    }

    public Set<MoleculeType> getCatalystElements() {
		return getCatalystConjunctions().parallelStream().map(c -> MoleculeType.valuesOf(StringUtils.split(c.getName(), '&'))).flatMap(Collection::stream).collect(Collectors.toSet());
    }


    public int getReactantCoefficient(MoleculeType reactant) {
        return reactantCoefficient.getOrDefault(reactant, 1);
    }

    public void setReactantCoefficient(MoleculeType reactant, int coefficient) {
        reactantCoefficient.put(reactant, coefficient);
    }

    public int getProductCoefficient(MoleculeType product) {
        return productCoefficient.getOrDefault(product, 1);
    }

    public void setProductCoefficient(MoleculeType product, int coefficient) {
        productCoefficient.put(product, coefficient);
    }

    /**
     * does any reactant or product have a coefficient other than 1?
     */
    public boolean hasCoefficients() {
        return reactantCoefficient.values().stream().anyMatch(c -> c != 1) || productCoefficient.values().stream().anyMatch(c -> c != 1);
    }

    public List<Reaction> allAsForward() {
        return switch (getDirection()) {
            case forward -> {
                var forward = new Reaction(Reaction.this.name, this);
                yield List.of(forward);
            }
            case reverse -> {
                var reverse = new Reaction(Reaction.this.name, this);
                reverse.swapReactantsAndProducts();
                reverse.setDirection(Direction.forward); // reactants and products have been swapped, so this now runs forward
                yield List.of(reverse);
            }
            case both -> {
                var forward = new Reaction(Reaction.this.name + "[+]", this);
                forward.setDirection(Direction.forward);
                var reverse = new Reaction(Reaction.this.name + "[-]", this);
                reverse.swapReactantsAndProducts();
                reverse.setDirection(Direction.forward);
                yield List.of(forward, reverse);
            }
        };
    }

    private void swapReactantsAndProducts() {
        var products = new ArrayList<>(getProducts());
        getProducts().clear();
        getProducts().addAll(getReactants());
        getReactants().clear();
        getReactants().addAll(products);

        var coefficients = new HashMap<>(productCoefficient);
        productCoefficient.clear();
        productCoefficient.putAll(reactantCoefficient);
        reactantCoefficient.clear();
        reactantCoefficient.putAll(coefficients);
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof Reaction reaction)) return false;
        return name.equals(reaction.name) &&
               reactants.equals(reaction.reactants) &&
               products.equals(reaction.products) &&
               catalysts.equals(reaction.catalysts) &&
               inhibitions.equals(reaction.inhibitions) &&
                reactantCoefficient.equals(reaction.reactantCoefficient) &&
                productCoefficient.equals(reaction.productCoefficient) &&
                direction == reaction.direction;
    }

    @Override
    public int hashCode() {
        return Objects.hash(name, reactants, products, catalysts, inhibitions, reactantCoefficient, productCoefficient, direction);
    }
}
