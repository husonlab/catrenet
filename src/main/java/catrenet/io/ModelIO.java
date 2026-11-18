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
import jloda.util.StringUtils;

import java.io.*;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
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
		var reactionLines = new ArrayList<String>();

		for (var classified : classify(lines)) {
			switch (classified.type()) {
				case COMMENT -> {
					if (!comments.isEmpty())
						comments.append("\n"); // keep each comment on its own line
					comments.append(classified.rec().raw());
				}
				case FOODSET -> foodItems.addAll(splitFoodItems(classified.foodItems()));
				case REACTION -> reactionLines.add(classified.rec().raw());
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
			for (var reactionLine : reactionLines) {
				if (!reactionLine.isBlank()) {
					var name = explicitReactionName(reactionLine, tabbedFormat);
					if (name != null && !name.isEmpty())
						explicitNames.add(name);
				}
			}

			final var reactions = new ArrayList<Reaction>(reactionLines.size());
			var usesFormalFood = false;
			var autoNameCount = 0;
			for (var reactionLine : reactionLines) {
				if (!reactionLine.isBlank()) {
					if (isUnnamedReactionLine(reactionLine, tabbedFormat)) { // auto-name any reaction that the user didn't name
						String autoName;
						do {
							autoName = "r" + (++autoNameCount);
						} while (explicitNames.contains(autoName));
						reactionLine = autoName + ": " + reactionLine.trim();
					}
					var reaction = Reaction.parse(reactionLine, auxReactions, tabbedFormat);
					if (reactionNames.contains(reaction.getName()))
						throw new IOException("Multiple reactions have the same name: " + reaction.getName());
					reactions.add(reaction);
					reactionNames.add(reaction.getName());
					if (!usesFormalFood && reaction.getCatalystElements().contains(FORMAL_FOOD))
						usesFormalFood = true;
				}
			}
			// all at once, a system with thousands of reactions is slow to build one reaction at a time
			if (usesFormalFood && !reactionSystem.getFoods().contains(FORMAL_FOOD))
				reactionSystem.getFoods().add(FORMAL_FOOD);
			reactionSystem.getReactions().addAll(reactions);
		}
		return comments.toString();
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

		var catalystFree = reaction.getCatalysts().equals(FORMAL_FOOD.getName());
		if (reactionNotation == ReactionNotation.Tabbed) {
			return String.format("%s\t%s %s %s\t%s%s",
					reaction.getName(), StringUtils.toString(reaction.getReactants(), " + "),
					arrow, StringUtils.toString(reaction.getProducts(), " + "), (catalystFree ? "" : reaction.getCatalysts()),
					(reaction.getInhibitions().isEmpty() ? "" : "\t" + StringUtils.toString(reaction.getInhibitions(), " ")));
		} else {
			var reactantString = StringUtils.toString(reaction.getReactants(), " + ");
			var catalystString = (catalystFree ? "" : "[%s]".formatted((reactionNotation == ReactionNotation.Full ? reaction.getCatalysts() : reaction.getCatalysts().replaceAll("\\s*,\\s*", " "))));
			var inhibitorString = (reaction.getInhibitions().isEmpty() ? " " : " {" + StringUtils.toString(reaction.getInhibitions(), reactionNotation == ReactionNotation.Full ? "," : " ") + "} ");
			var productString = StringUtils.toString(reaction.getProducts(), " + ");
			return String.format("%s : %s %s%s%s %s", reaction.getName(), reactantString, catalystString, inhibitorString, arrow, productString);
		}
	}
}
