/*
 *  PolymerModel.java Copyright (C) 2024 Daniel H. Huson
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

package catrenet.algorithm;

import catrenet.model.MoleculeType;
import catrenet.model.Reaction;
import catrenet.model.ReactionSystem;
import jloda.util.StringUtils;
import org.apache.commons.math3.distribution.BinomialDistribution;
import org.apache.commons.math3.random.Well19937c;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * implements the polymer model
 * Based on notes by Mike Steel
 * Daniel Huson, 8.2023
 */
public class PolymerModel implements IDescribed {
	public static String Name = "PolymerModel";
	private Parameters inputParameters;

	/**
	 * constructor
	 */
	public PolymerModel() {
	}

	public String getName() {
		return Name;
	}

	@Override
	public String getDescription() {
		return "runs the polymer model with alphabet-size a, food set max length k, polymer max length n and mean number of catalyzed reactions m";
	}

	public ReactionSystem apply() {
		if (inputParameters != null) {
			return apply(inputParameters.a, inputParameters.k, inputParameters.n, inputParameters.m, inputParameters.seed);
		} else
			return null;
	}

	/**
	 * runs the polymer model with alphabet-size k, polymer length n and mean number of catalyzed reactions m
	 *
	 * @param a    alphabet size
	 * @param k    food items max length
	 * @param n    polymer max length
	 * @param m    mean number of reactions catalyzed by any molecule (Poisson distribution)
	 * @param r the replicateNumber
	 * @return reaction system
	 */
	public static ReactionSystem apply(int a, int k, int n, double m, int r) {
		final var problem = checkParameters(a, k, n, m);
		if (problem != null)
			throw new IllegalArgumentException(problem);

		var reactionSystem = new ReactionSystem("PolymerModel_a%d_k%d_n%d_m%s_r%d".formatted(a, k, n, StringUtils.removeTrailingZerosAfterDot("%.2f", m), r));

		var foodNames = new ArrayList<String>();
		createPolymersRec(a, k, "", foodNames);
		reactionSystem.getFoods().addAll(foodNames.stream().map(MoleculeType::valueOf).toList());

		var polymers = new ArrayList<String>();
		createPolymersRec(a, n, "", polymers);

		if (false)
			System.err.println("Polymers:\n" + StringUtils.toString(polymers, "\n"));

		var reactions = new ArrayList<Reaction>();

		var count = 0;
		for (var polymer : polymers) {
			for (var i = 1; i < polymer.length(); i++) {
				var prefix = polymer.substring(0, i);
				var suffix = polymer.substring(i);
				var reaction = new Reaction(String.format("r%03d", (++count)));
				reaction.getReactants().add(MoleculeType.valueOf(prefix));
				reaction.getReactants().add(MoleculeType.valueOf(suffix));
				reaction.getProducts().add(MoleculeType.valueOf(polymer));
				reaction.setDirection(Reaction.Direction.both);
				reactions.add(reaction);
			}
		}

		var random = new Random(r);
		// var distribution = new PoissonDistribution(new Well19937c(r), m, 1.0E-12, 10000000);
		var distribution = new BinomialDistribution(new Well19937c(r), reactions.size(), m / reactions.size());

		for (var polymer : polymers) {
			var replicate = distribution.sample();
			while (replicate > 0) {
				var reaction = reactions.get(random.nextInt(reactions.size()));
				var catalysts = reaction.getCatalysts();
				if (catalysts.isBlank())
					reaction.setCatalysts(polymer);
				else if (!("," + catalysts + ",").contains("," + polymer + ",")) // drawn before: don't list the polymer twice
					reaction.setCatalysts(catalysts + "," + polymer);
				replicate--;
			}
		}

		for (var reaction : reactions) {
			if (!reaction.getCatalysts().isBlank())
				reactionSystem.getReactions().add(reaction);
		}
		return reactionSystem;
	}

	/**
	 * checks the parameters of the polymer model
	 *
	 * @param a alphabet size
	 * @param k food items max length
	 * @param n polymer max length
	 * @param m mean number of reactions catalyzed by any molecule
	 * @return null, if the parameters can be used, otherwise what is wrong with them
	 */
	public static String checkParameters(int a, int k, int n, double m) {
		if (a < 1 || a > 26)
			return "The alphabet size must be between 1 and 26, the letters a to z are used";
		if (k < 1)
			return "The maximum length of food molecules must be at least 1";
		if (n < 2)
			return "The maximum length of polymers must be at least 2, a shorter polymer can't be made from two others";
		if (Double.isNaN(m) || m < 0)
			return "The mean number of catalyzed reactions must not be negative";
		final var numberOfReactions = numberOfReactions(a, n);
		if (numberOfReactions > 20000000)
			return String.format("These settings give %,.0f reactions, which is too many. Reduce the alphabet size or the maximum length of polymers", numberOfReactions);
		if (m > numberOfReactions)
			return String.format("The mean number of catalyzed reactions can't be larger than the number of reactions, which is %,.0f for these settings", numberOfReactions);
		return null;
	}

	/**
	 * the number of reactions of the model before catalysts are assigned: one for each way to split a polymer in two
	 */
	private static double numberOfReactions(int a, int n) {
		var count = 0.0;
		for (var length = 2; length <= n; length++) {
			count += Math.pow(a, length) * (length - 1);
		}
		return count;
	}

	private static void createPolymersRec(int r, int k, String prefix, List<String> molecules) {
		if (k > 0) {
			for (var i = 0; i < r; i++) {
				var polymer = prefix + (char) ('a' + i);
				molecules.add(polymer);
			}
			for (var i = 0; i < r; i++) {
				var polymer = prefix + (char) ('a' + i);
				createPolymersRec(r, k - 1, polymer, molecules);
			}
		}
	}

	public Parameters getInputParameters() {
		return inputParameters;
	}

	public void setInputParameters(Parameters inputParameters) {
		this.inputParameters = inputParameters;
	}

	public record Parameters(int a, int k, int n, double m, int seed) {
	}
}

