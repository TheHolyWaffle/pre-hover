package com.theholywaffle.prehover;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import org.junit.Test;

public class FuzzyMatchTest
{
	@Test
	public void matchedLettersAreMarked()
	{
		assertEquals("Farming Guild".replaceAll("[^FrmGld]", "."), marked("frm gld", "Farming Guild"));
		// The best word: at its start.
		assertEquals("........ra.", marked("ra", "Veranda ran"));
		assertNull(FuzzyMatch.of("zzz", "Farming Guild"));
	}

	private static String marked(String query, String text)
	{
		boolean[] marks = FuzzyMatch.of(query, text).getMarks();
		StringBuilder out = new StringBuilder();
		for (int i = 0; i < text.length(); i++)
		{
			out.append(marks[i] ? text.charAt(i) : '.');
		}
		return out.toString();
	}

	@Test
	public void wordsMatchWithinOneWordBestFirst()
	{
		assertTrue(FuzzyMatch.score("frm gld", "Farming Guild") > 0);
		assertTrue(FuzzyMatch.score("guild farm", "Farming Guild") > 0);
		assertEquals(0, FuzzyMatch.score("dlig", "Farming Guild"));
		assertEquals(0, FuzzyMatch.score("farm x", "Farming Guild"));
		// Letters spread over several words don't match.
		assertEquals(0, FuzzyMatch.score("ranarr", "Teleport to House > Cast teleport anyway via Portal"));
		assertTrue(FuzzyMatch.score("ran", "Ranarr weed") > FuzzyMatch.score("ran", "Veranda"));
		assertTrue(FuzzyMatch.score("ran", "Veranda") > FuzzyMatch.score("ran", "Rope ladder"));
	}
}
