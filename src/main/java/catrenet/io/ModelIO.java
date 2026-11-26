/*
 *  ModelIO.java Copyright (C) 2024 Daniel H. Huson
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

package catrenet.io;

import catrenet.model.MoleculeType;
import catrenet.model.Reaction;
import catrenet.model.ReactionSystem;
import catrenet.settings.ArrowNotation;
import catrenet.settings.ReactionNotation;
import jloda.util.Basic;
import jloda.util.IOExceptionWithLineNumber;
import jloda.util.StringUtils;

import java.io.*;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.stream.Collectors;

import static catrenet.io.LineRec.FOOD_BLOCK_START_P;

/**
 * input and output of model
 * Daniel Huson, 7.2019
 */
public class ModelIO {
	public static final MoleculeType FORMAL_FOOD = MoleculeType.valueOf("$");

	/**
	 * the text of the two input areas: the food items and the reactions, each as written
	 *
	 * @param food      the content of the food input area
	 * @param reactions the content of the reactions input area
	 * @param foodLast  in the file, the food lines come after the reactions
	 */
	public record InputText(String food, String reactions, boolean foodLast) {
	}

	/**
	 * a problem in the text of one of the two input areas
	 */
	public static class InputException extends IOException {
		private final boolean inFood;
		private final int line;

		/**
		 * @param message the problem
		 * @param inFood  the problem is in the food input area, otherwise it is in the reactions input area
		 * @param line    the line in that input area, starting at 1, or 0, if unknown
		 */
		public InputException(String message, boolean inFood, int line) {
			super((inFood ? "Food" : "Reactions") + (line > 0 ? ", line " + line : "") + ": " + message);
			this.inFood = inFood;
			this.line = line;
		}

		public boolean isInFood() {
			return inFood;
		}

		public int getLine() {
			return line;
		}
	}

	/**
	 * a line of the input, the kind of line that it is, and for a food line the food items that it lists, as written
	 */
	private record ClassifiedLine(LineRec rec, LineRec.LineType type, String foodItems) {
	}

	/**
	 * read a CRS
	 *
	 * @param reactionSystem   the reactions and food items are added to this system
	 * @param r                the reader
	 * @param reactionNotation determines whether the reactions are in tabbed format
	 * @return all comment lines
	 */
	public static String read(ReactionSystem reactionSystem, Reader r, ReactionNotation reactionNotation) throws IOException {
		final BufferedReader br;
		if (r instanceof BufferedReader)
			br = (BufferedReader) r;
		else
			br = new BufferedReader(r);

		var lines = new ArrayList<String>();
		String line;
		while ((line = br.readLine()) != null) {
			lines.add(line);
		}

		var comments = new StringBuilder();
		var foodItems = new ArrayList<String>();
		var reactionLines = new ArrayList<LineRec>();

		for (var classified : classify(lines)) {
			switch (classified.type()) {
				case COMMENT -> {
					if (!comments.isEmpty())
						comments.append("\n"); // keep each comment on its own line
					comments.append(classified.rec().raw());
				}
				case FOODSET -> foodItems.addAll(splitFoodItems(classified.foodItems()));
				case REACTION -> reactionLines.add(classified.rec());
				default -> {
				}
			}
		}

		final var reactionNames = new HashSet<String>();
		final var auxReactions = new HashSet<Reaction>();

		if (!foodItems.isEmpty()) {
			final var present = new HashSet<>(reactionSystem.getFoods()); // don't add a food item a second time
			reactionSystem.getFoods().addAll(foodItems.stream().map(MoleculeType::valueOf).filter(f -> !present.contains(f)).collect(Collectors.toSet()));
		}

		if (!reactionLines.isEmpty()) {
			final var tabbedFormat = reactionNotation.equals(ReactionNotation.Tabbed);

			// collect the explicitly given names first, so that auto-generated names can't collide with them:
			final var explicitNames = new HashSet<String>();
			for (var rec : reactionLines) {
				var name = explicitReactionName(rec.raw(), tabbedFormat);
				if (name != null && !name.isEmpty())
					explicitNames.add(name);
			}

			final var reactions = new ArrayList<Reaction>(reactionLines.size());
			var usesFormalFood = false;
			var autoNameCount = 0;
			for (var rec : reactionLines) {
				var reactionLine = rec.raw();
				if (isUnnamedReactionLine(reactionLine, tabbedFormat)) { // auto-name any reaction that the user didn't name
					String autoName;
					do {
						autoName = "r" + (++autoNameCount);
					} while (explicitNames.contains(autoName));
					reactionLine = autoName + ": " + reactionLine.trim();
				}
				final Reaction reaction;
				try {
					reaction = Reaction.parse(reactionLine, auxReactions, tabbedFormat);
				} catch (IOException ex) {
					throw new IOExceptionWithLineNumber(rec.lineNo(), ex); // so that the line can be shown to the user
				}
				if (reactionNames.contains(reaction.getName()))
					throw new IOExceptionWithLineNumber("Multiple reactions have the same name: " + reaction.getName(), rec.lineNo());
				reactions.add(reaction);
				reactionNames.add(reaction.getName());
				if (!usesFormalFood && reaction.getCatalystElements().contains(FORMAL_FOOD))
					usesFormalFood = true;
			}
			// all at once, a system with thousands of reactions is slow to build one reaction at a time
			if (usesFormalFood && !reactionSystem.getFoods().contains(FORMAL_FOOD))
				reactionSystem.getFoods().add(FORMAL_FOOD);
			reactionSystem.getReactions().addAll(reactions);
		}
		return comments.toString();
	}

	/**
	 * parses the text of the two input areas
	 *
	 * @param foodText        the content of the food input area
	 * @param reactionsText   the content of the reactions input area
	 * @param defaultNotation the notation to assume, if the reactions text does not show which notation it uses
	 * @return the reaction system
	 * @throws InputException if the text can't be parsed. It says in which input area and on which line the problem is
	 */
	public static ReactionSystem parse(String foodText, String reactionsText, ReactionNotation defaultNotation) throws IOException {
		final var reactionSystem = new ReactionSystem();
		reactionSystem.getFoods().addAll(parseFoodText(foodText).stream().map(MoleculeType::valueOf).collect(Collectors.toSet()));

		// the text is kept as typed, so its notation need not be the one that is used for output:
		final var notation = ReactionNotation.detectNotation(Arrays.asList(reactionsText.split("\\R")));
		try {
			read(reactionSystem, new StringReader("Reactions:\n" + reactionsText), notation != null ? notation.getFirst() : defaultNotation);
		} catch (IOExceptionWithLineNumber ex) { // the line number counts the line that was put in front of the text
			throw new InputException(ex.getMessage().replaceFirst("^Line \\d+: ", ""), false, (int) ex.getLineNumber() - 1);
		} catch (IOException ex) {
			throw new InputException(ex.getMessage(), false, 0);
		}
		return reactionSystem;
	}

	/**
	 * determines, for each line of the input, whether it is blank, a comment, a food line or a reaction.
	 * A line that contains an arrow is a reaction. Otherwise, a line that starts with Food: or FoodSet: starts a
	 * block of food lines, which ends at the next reaction or food line. A line that starts with Food or FoodSet,
	 * without a colon, is a single food line. A line that starts with F: is a food line if it is the first or the
	 * last line, but not both
	 *
	 * @param inputLines the lines
	 * @return the classified lines, in the same order
	 */
	private static List<ClassifiedLine> classify(List<String> inputLines) {
		var lines = new ArrayList<LineRec>(inputLines.size());
		for (var i = 0; i < inputLines.size(); i++) {
			var line = inputLines.get(i);
			if (i == 0 && line.startsWith("\uFEFF"))
				line = line.substring(1); // UTF-8 byte order mark, as written by some editors
			lines.add(new LineRec(i, line));
		}

		// Identify first and last content lines
		int firstContentIdx = -1, lastContentIdx = -1;
		for (int i = 0; i < lines.size(); i++)
			if (lines.get(i).isContent()) {
				firstContentIdx = i;
				break;
			}
		for (int i = lines.size() - 1; i >= 0; i--)
			if (lines.get(i).isContent()) {
				lastContentIdx = i;
				break;
			}

		// Unique-end F: rule (exactly one end is F:)
		boolean startIsF = firstContentIdx >= 0 && lines.get(firstContentIdx).startsWithFoodF();
		boolean endIsF = lastContentIdx >= 0 && lines.get(lastContentIdx).startsWithFoodF();
		boolean uniqueEndF = startIsF ^ endIsF;

		var result = new ArrayList<ClassifiedLine>(lines.size());

		boolean inFoodBlock = false;
		for (var rec : lines) {
			if (rec.isBlank()) {
				result.add(new ClassifiedLine(rec, LineRec.LineType.BLANK, null));
				continue;
			}
			if (rec.trimmed().equalsIgnoreCase("reactions:")) {
				result.add(new ClassifiedLine(rec, LineRec.LineType.REACTIONS_HEADER, null));
				continue;
			}
			if (rec.isComment()) {
				result.add(new ClassifiedLine(rec, LineRec.LineType.COMMENT, null));
				continue;
			}

			if (inFoodBlock) {
				// A reaction or another food line ends the Food: block *before* this line.
				// (an unnamed reaction has no colon, but always has an arrow)
				if (rec.endsFoodBlock()) {
					inFoodBlock = false;
					// fall through to classify this line normally
				} else {
					// This line is part of the ongoing Food: block
					result.add(new ClassifiedLine(rec, LineRec.LineType.FOODSET, rec.trimmed()));
					continue;
				}
			}

			// Not inside a Food: block — classify the current line
			if (rec.containsArrow()) {
				// a line with an arrow is always a reaction, also one that is named Food or F
				result.add(new ClassifiedLine(rec, LineRec.LineType.REACTION, null));
				continue;
			}

			var mBlk = FOOD_BLOCK_START_P.matcher(rec.raw());
			if (mBlk.find()) {
				// Start Food: block, there may be items on the same line after 'Food:'
				result.add(new ClassifiedLine(rec, LineRec.LineType.FOODSET, mBlk.group(1).trim()));
				inFoodBlock = true;
				continue;
			}

			if (rec.startsFoodSimple()) {
				// Single-line "Food ..." or "FoodSet ..." (no colon)
				var m = LineRec.FOOD_SIMPLE_ITEMS_P.matcher(rec.raw());
				result.add(new ClassifiedLine(rec, LineRec.LineType.FOODSET, m.find() ? m.group(1).trim() : ""));
				continue;
			}

			if (rec.startsWithFoodF() && uniqueEndF && (rec.idx() == firstContentIdx || rec.idx() == lastContentIdx)) {
				// Ambiguous "F:" line — FoodSet only if unique first-or-last content line
				var m = LineRec.F_COLON_ITEMS_P.matcher(rec.raw());
				result.add(new ClassifiedLine(rec, LineRec.LineType.FOODSET, m.find() ? m.group(1).trim() : ""));
				continue;
			}
			// Default: reaction
			result.add(new ClassifiedLine(rec, LineRec.LineType.REACTION, null));
		}
		return result;
	}

	/**
	 * splits a list of food items, as written, into the items. Items are separated by commas or white space.
	 * A colon is part of a name, as in C16:0
	 */
	private static List<String> splitFoodItems(String items) {
		return Arrays.stream(items.trim().split("[,\\s]+")).filter(s -> !s.isEmpty()).collect(Collectors.toList());
	}

	/**
	 * gets the food items that are listed in the food input area. Each line lists items that are separated by commas
	 * or white space. A leading Food:, FoodSet: or F: is ignored, and so are lines that start with #
	 *
	 * @param foodText the content of the food input area
	 * @return the names of the food items, in the order of their first appearance
	 * @throws IOException if a line contains an arrow, such a line is a reaction
	 */
	public static List<String> parseFoodText(String foodText) throws IOException {
		var result = new LinkedHashSet<String>();
		var lineNumber = 0;
		for (var line : foodText.split("\\R")) {
			lineNumber++;
			var rec = new LineRec(0, line);
			if (rec.isContent()) {
				if (rec.containsArrow())
					throw new InputException("This is a reaction, not a list of food items: " + rec.trimmed(), true, lineNumber);
				result.addAll(splitFoodItems(foodItemsOfLine(line)));
			}
		}
		return new ArrayList<>(result);
	}

	/**
	 * gets the food items of a line of the food input area, as written, without any leading Food:, FoodSet: or F:
	 */
	private static String foodItemsOfLine(String line) {
		for (var pattern : List.of(FOOD_BLOCK_START_P, LineRec.F_COLON_ITEMS_P, LineRec.FOOD_SIMPLE_ITEMS_P)) {
			var m = pattern.matcher(line);
			if (m.find())
				return m.group(1).trim();
		}
		return line.trim();
	}

	/**
	 * splits the lines of a file into the text of the food input area and the text of the reactions input area.
	 * Nothing is rewritten: comments and blank lines stay where they are, and food items and reactions are kept as
	 * written. Only the food lines are taken out, and their Food: is dropped
	 *
	 * @param lines the lines of a file
	 * @return the food text and the reactions text
	 */
	public static InputText split(List<String> lines) {
		var food = new ArrayList<String>();
		var reactions = new ArrayList<String>();

		var onlyCommentsSoFar = true; // only comment and blank lines so far
		var skipBlank = false; // skip the blank line that separates the food lines from what follows
		LineRec.LineType first = null; // of the food lines and reactions
		LineRec.LineType last = null;
		for (var classified : classify(lines)) {
			var type = classified.type();
			if (type == LineRec.LineType.FOODSET || type == LineRec.LineType.REACTION) {
				if (first == null)
					first = type;
				last = type;
			}
			switch (type) {
				case FOODSET -> {
					if (!classified.foodItems().isEmpty())
						food.add(classified.foodItems());
					if (onlyCommentsSoFar && !reactions.isEmpty() && !reactions.get(reactions.size() - 1).isBlank())
						reactions.add(""); // keeps the comments at the top of the file above the food line
					skipBlank = true;
				}
				case BLANK -> {
					if (skipBlank)
						skipBlank = false;
					else
						reactions.add(classified.rec().raw());
				}
				default -> {
					if (type != LineRec.LineType.COMMENT)
						onlyCommentsSoFar = false;
					skipBlank = false;
					reactions.add(classified.rec().raw());
				}
			}
		}
		return new InputText(String.join("\n", food), String.join("\n", trimBlankLines(reactions)),
				first == LineRec.LineType.REACTION && last == LineRec.LineType.FOODSET);
	}

	/**
	 * puts the text of the food input area and the text of the reactions input area together, as the content of a
	 * file. Both are written as typed. Each line of food items is written with a leading Food:. The food lines come
	 * first, but below any comments that the reactions text starts with, if these are followed by a blank line.
	 * This is the inverse of split()
	 *
	 * @param foodText      the content of the food input area
	 * @param reactionsText the content of the reactions input area
	 * @param foodLast      write the food lines after the reactions, as some files have them
	 * @return the content of the file
	 */
	public static String compose(String foodText, String reactionsText, boolean foodLast) {
		var reactions = trimBlankLines(Arrays.asList(reactionsText.split("\\R", -1)));

		var food = new ArrayList<String>();
		var hasFoodLine = false;
		for (var line : foodText.split("\\R")) {
			var rec = new LineRec(0, line);
			if (rec.isComment() || rec.containsArrow())
				food.add(line); // not a line of food items, written as typed
			else if (!rec.isBlank()) {
				var items = foodItemsOfLine(line);
				if (!items.isEmpty()) {
					food.add("Food: " + items);
					hasFoodLine = true;
				}
			}
		}
		if (!hasFoodLine)
			food.add("Food:");

		// the first line that is not blank, not a comment and not the line 'Reactions:'
		var firstContent = 0;
		while (firstContent < reactions.size() && !isContentLine(reactions.get(firstContent)))
			firstContent++;

		final int foodPosition; // number of lines of the reactions text that are written before the food lines
		if (firstContent == reactions.size())
			foodPosition = reactions.size(); // only comments
		else if (foodLast)
			foodPosition = reactions.size();
		else if (!new LineRec(0, reactions.get(firstContent)).endsFoodBlock())
			foodPosition = reactions.size(); // not a reaction, would be taken to be a further food line if it came next
		else {
			var lastBlank = firstContent - 1;
			while (lastBlank >= 0 && !reactions.get(lastBlank).isBlank())
				lastBlank--;
			foodPosition = lastBlank + 1; // comments that are directly above the first reaction stay with it
		}

		var result = new ArrayList<>(reactions.subList(0, foodPosition));
		if (foodPosition == reactions.size() && foodPosition > 0)
			result.add("");
		result.addAll(food);
		if (foodPosition < reactions.size()) {
			result.add("");
			result.addAll(reactions.subList(foodPosition, reactions.size()));
		}
		return String.join("\n", result) + "\n";
	}

	/**
	 * rewrites the reactions in the text of the reactions input area in the given notation. Comments and blank lines
	 * stay where they are, and coefficients are kept
	 *
	 * @param reactionsText    the content of the reactions input area
	 * @param defaultNotation  the notation to assume, if the reactions text does not show which notation it uses
	 * @param reactionNotation the notation to use
	 * @param arrowNotation    the arrows to use
	 * @return the rewritten text
	 * @throws IOException if the text can't be parsed
	 */
	public static String reformat(String reactionsText, ReactionNotation defaultNotation, ReactionNotation reactionNotation, ArrowNotation arrowNotation) throws IOException {
		final var reactions = parse("", reactionsText, defaultNotation).getReactions().iterator();

		final var lines = new ArrayList<String>();
		lines.add("Reactions:"); // as in parse(), so that the lines are classified in the same way
		lines.addAll(Arrays.asList(reactionsText.split("\\R", -1)));

		final var result = new ArrayList<String>();
		for (var classified : classify(lines).subList(1, lines.size())) {
			if (classified.type() == LineRec.LineType.REACTION) {
				if (!reactions.hasNext())
					throw new IOException("Can't rewrite reactions");
				result.add(toString(reactions.next(), reactionNotation, arrowNotation, true));
			} else
				result.add(classified.rec().raw());
		}
		if (reactions.hasNext())
			throw new IOException("Can't rewrite reactions");
		return String.join("\n", result);
	}

	/**
	 * rewrites the text of the food input area in the given notation, in which food items are separated either by
	 * commas or by spaces. The items stay on their lines and in their order
	 *
	 * @param foodText         the content of the food input area
	 * @param reactionNotation the notation to use
	 * @return the rewritten text
	 * @throws IOException if the text can't be parsed
	 */
	public static String reformatFood(String foodText, ReactionNotation reactionNotation) throws IOException {
		parseFoodText(foodText); // reports a line that is not a list of food items

		final var result = new ArrayList<String>();
		for (var line : foodText.split("\\R", -1)) {
			if (new LineRec(0, line).isContent())
				result.add(String.join(reactionNotation == ReactionNotation.Full ? ", " : " ", splitFoodItems(foodItemsOfLine(line))));
			else
				result.add(line);
		}
		return String.join("\n", result);
	}

	/**
	 * is this line not blank, not a comment and not the line 'Reactions:'?
	 */
	private static boolean isContentLine(String line) {
		var rec = new LineRec(0, line);
		return rec.isContent() && !rec.trimmed().equalsIgnoreCase("reactions:");
	}

	/**
	 * removes blank lines from the start and the end of a list of lines
	 */
	private static List<String> trimBlankLines(List<String> lines) {
		var from = 0;
		while (from < lines.size() && lines.get(from).isBlank())
			from++;
		var to = lines.size();
		while (to > from && lines.get(to - 1).isBlank())
			to--;
		return new ArrayList<>(lines.subList(from, to));
	}

	/**
	 * does the given reaction line lack a leading reaction name?
	 * A line counts as unnamed if it has an arrow, but no colon in front of the arrow.
	 * Lines without an arrow are left alone, so that Reaction.parse() can report the real problem
	 *
	 * @return true, if the line needs to be given a name
	 */
	private static boolean isUnnamedReactionLine(String line, boolean tabbedFormat) {
		if (tabbedFormat)
			return false; // in tabbed format the name is the first column
		var arrowPos = arrowPosition(line);
		if (arrowPos == -1)
			return false;
		var colonPos = line.indexOf(':');
		return colonPos == -1 || colonPos > arrowPos;
	}

	/**
	 * gets the name that the user explicitly gave a reaction line
	 *
	 * @return name, or null, if the line is unnamed
	 */
	private static String explicitReactionName(String line, boolean tabbedFormat) {
		if (tabbedFormat) {
			var tabPos = line.indexOf('\t');
			return tabPos == -1 ? null : line.substring(0, tabPos).trim();
		}
		if (isUnnamedReactionLine(line, false))
			return null;
		var colonPos = line.indexOf(':');
		return colonPos == -1 ? null : line.substring(0, colonPos).trim();
	}

	/**
	 * gets the position of the first arrow in a reaction line
	 *
	 * @return position, or -1, if there is no arrow
	 */
	private static int arrowPosition(String line) {
		var normalized = line.replaceAll("->", "=>").replaceAll("<-", "<="); // as in Reaction.parse(), lengths are preserved
		var forward = normalized.indexOf("=>");
		var reverse = normalized.indexOf("<=");
		if (forward == -1)
			return reverse;
		else if (reverse == -1)
			return forward;
		else
			return Math.min(forward, reverse);
	}


	/**
	 * write model as string
	 *
	 * @return string
	 */
	public static String toString(ReactionSystem reactionSystem, boolean includeFood, ReactionNotation reactionNotation, ArrowNotation arrowNotation) {
		try (StringWriter w = new StringWriter()) {
			write(reactionSystem, w, includeFood, reactionNotation, arrowNotation);
			return w.toString();
		} catch (IOException e) {
			Basic.caught(e);
			return "";
		}
	}

	/**
	 * write model
	 *
	 * @param includeFood include food line
	 */
	public static void write(ReactionSystem reactionSystem, Writer w, boolean includeFood, ReactionNotation reactionNotation, ArrowNotation arrowNotation) throws IOException {
		if (includeFood) {
			w.write("Food: " + getFoodString(reactionSystem, reactionNotation) + "\n\n");
		}

		for (Reaction reaction : reactionSystem.getReactions()) {
			w.write(toString(reaction, reactionNotation, arrowNotation) + "\n");
		}
	}


	/**
	 * get the food string
	 *
	 * @return food string
	 */
	public static String getFoodString(ReactionSystem reactionSystem, ReactionNotation reactionNotation) {
		try (StringWriter w = new StringWriter()) {
			w.write(StringUtils.toString(reactionSystem.getFoods().stream().filter(s -> !s.equals(FORMAL_FOOD)).collect(Collectors.toList()), reactionNotation == ReactionNotation.Full ? ", " : " "));
			return w.toString();
		} catch (IOException ex) {
			return "";
		}
	}

	public static String toString(Reaction reaction, ReactionNotation reactionNotation, ArrowNotation arrowNotation) {
		return toString(reaction, reactionNotation, arrowNotation, false);
	}

	/**
	 * write a reaction
	 *
	 * @param includeCoefficients write the coefficients of reactants and products, where they differ from 1
	 */
	public static String toString(Reaction reaction, ReactionNotation reactionNotation, ArrowNotation arrowNotation, boolean includeCoefficients) {
		final String arrow;
		switch (reaction.getDirection()) {
			default:
			case forward:
				arrow = (arrowNotation == ArrowNotation.UsesEquals ? "=>" : "->");
				break;
			case reverse:
				arrow = (arrowNotation == ArrowNotation.UsesEquals ? "<=" : "<-");
				break;
			case both:
				arrow = (arrowNotation == ArrowNotation.UsesEquals ? "<=>" : "<->");
				break;
		}

		final String reactantString;
		final String productString;
		if (includeCoefficients) {
			reactantString = reaction.getReactants().stream().map(m -> (reaction.getReactantCoefficient(m) != 1 ? reaction.getReactantCoefficient(m) + " " : "") + m.getName()).collect(Collectors.joining(" + "));
			productString = reaction.getProducts().stream().map(m -> (reaction.getProductCoefficient(m) != 1 ? reaction.getProductCoefficient(m) + " " : "") + m.getName()).collect(Collectors.joining(" + "));
		} else {
			reactantString = StringUtils.toString(reaction.getReactants(), " + ");
			productString = StringUtils.toString(reaction.getProducts(), " + ");
		}

		var catalystFree = reaction.getCatalysts().equals(FORMAL_FOOD.getName());
		if (reactionNotation == ReactionNotation.Tabbed) {
			return String.format("%s\t%s %s %s\t%s%s",
					reaction.getName(), reactantString,
					arrow, productString, (catalystFree ? "" : reaction.getCatalysts()),
					(reaction.getInhibitions().isEmpty() ? "" : "\t" + StringUtils.toString(reaction.getInhibitions(), " ")));
		} else {
			var catalystString = (catalystFree ? "" : " [%s]".formatted((reactionNotation == ReactionNotation.Full ? reaction.getCatalysts() : reaction.getCatalysts().replaceAll("\\s*,\\s*", " "))));
			var inhibitorString = (reaction.getInhibitions().isEmpty() ? "" : " {" + StringUtils.toString(reaction.getInhibitions(), reactionNotation == ReactionNotation.Full ? "," : " ") + "}");
			return String.format("%s : %s%s%s %s %s", reaction.getName(), reactantString, catalystString, inhibitorString, arrow, productString);
		}
	}
}
