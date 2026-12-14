package com.theholywaffle.prehover;

import java.util.regex.Matcher;
import java.util.regex.Pattern;
import lombok.Value;

/**
 * How well a search matches a text, ignoring case. Each word typed must fit in one word of the text: 3 a point at its
 * start, 2 anywhere in it, 1 with its letters in order but others between them.
 */
@Value
class FuzzyMatch
{
	private static final Pattern WORD = Pattern.compile("[\\p{L}\\p{N}]+");

	int score;
	/** Per letter of the text, whether the search matched it. */
	boolean[] marks;

	/** Null when {@code text} doesn't match, or {@code query} has no words. */
	static FuzzyMatch of(String query, String text)
	{
		String in = lower(text);
		boolean[] marks = new boolean[text.length()];
		int total = 0;
		Matcher typedWords = WORD.matcher(lower(query));
		while (typedWords.find())
		{
			String typed = typedWords.group();
			int best = 0;
			int[] bestFit = null;
			int bestStart = 0;
			Matcher word = WORD.matcher(in);
			while (word.find())
			{
				int[] fit = fit(typed, word.group());
				int tier = tier(fit, typed.length());
				if (tier > best)
				{
					best = tier;
					bestFit = fit;
					bestStart = word.start();
				}
			}
			if (best == 0)
			{
				return null;
			}
			total += best;
			for (int i : bestFit)
			{
				marks[bestStart + i] = true;
			}
		}
		return total == 0 ? null : new FuzzyMatch(total, marks);
	}

	static int score(String query, String text)
	{
		FuzzyMatch match = of(query, text);
		return match == null ? 0 : match.score;
	}

	/** Where in {@code word} the letters of {@code typed} are: in one piece if they can be, else each first in order. */
	private static int[] fit(String typed, String word)
	{
		int[] out = new int[typed.length()];
		int at = word.indexOf(typed);
		for (int i = 0; i < out.length; i++)
		{
			out[i] = at >= 0 ? at + i : word.indexOf(typed.charAt(i), i == 0 ? 0 : out[i - 1] + 1);
			if (out[i] < 0)
			{
				return null;
			}
		}
		return out;
	}

	private static int tier(int[] fit, int length)
	{
		if (fit == null)
		{
			return 0;
		}
		if (fit[fit.length - 1] - fit[0] >= length)
		{
			return 1;
		}
		return fit[0] == 0 ? 3 : 2;
	}

	/** Lower case letter by letter, so indices stay those of {@code text}. */
	private static String lower(String text)
	{
		StringBuilder out = new StringBuilder(text.length());
		for (char c : text.toCharArray())
		{
			out.append(Character.toLowerCase(c));
		}
		return out.toString();
	}
}
