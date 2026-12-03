package io.github.sspanak.tt9.ime.modes.helpers;

import androidx.annotation.NonNull;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;

import io.github.sspanak.tt9.util.TextTools;

/**
 * Customized build: puts the Chinese Pinyin words into a better order than the plain frequency order of the
 * database. The input are the dictionary entries as the database returns them, best frequency first, with the
 * transcription in front of the word, e.g. "NIMEN你们".
 *
 * The rules, from the strongest to the weakest:
 *   1. Words from PREFERRED always come first (when their reading fits the typed keys exactly).
 *   2. Exact matches come before longer words that only begin with the typed keys. Without this, a frequent long
 *      phrase such as "江泽民同志" (JIANGZEMINTONGZHI) is shown before "见" (JIAN) when typing 5-4-2-6.
 *   3. A longer syllable wins over two shorter ones: for 5-4-2-6, "连" (LIAN) comes before "立案" (LI + AN).
 *      Every needless split of the reading costs LONG_READING_PENALTY places.
 *   4. Rows that are not a full reading (the initials such as "ZJL", added by the abbreviation feature)
 *      are moved behind the full readings, by ABBREVIATION_PENALTY places.
 *   5. Otherwise the order of the database (the frequency, including what the user has been choosing) stays.
 */
public class PinyinRanker {
	/** How many places a word loses for every needless syllable split in its reading. */
	static final int LONG_READING_PENALTY = 10;

	/** How many places an abbreviation (or an irregular reading) loses. */
	static final int ABBREVIATION_PENALTY = 30;

	/**
	 * Words that must be offered first for their reading, because the frequency list rates a rival higher
	 * (for example 讲话 JIANGHUA is a textonym of 量化 LIANGHUA on the keys 5-4-2-6-4-4-8-2).
	 * Format: the transcription in capital letters + the word. Add more lines here when needed.
	 */
	private static final String[] PREFERRED = {
		"NIMEN你们",
		"NINHAO您好",
		"LIANGHUA量化",
	};

	private static final HashSet<String> PREFERRED_SET = new HashSet<>();
	static {
		Collections.addAll(PREFERRED_SET, PREFERRED);
	}


	private static class Item implements Comparable<Item> {
		final String entry;
		final int index;
		final int tier;
		final int score;

		Item(String entry, int index, int tier, int score) {
			this.entry = entry;
			this.index = index;
			this.tier = tier;
			this.score = score;
		}

		@Override
		public int compareTo(Item other) {
			if (tier != other.tier) return Integer.compare(tier, other.tier);
			if (score != other.score) return Integer.compare(score, other.score);
			return Integer.compare(index, other.index);
		}
	}


	/**
	 * @param entries         dictionary entries with their transcriptions, e.g. "BIAN变", in the database order
	 * @param sequenceLength  the count of the typed keys
	 * @return a new list with the same entries, in the new order
	 */
	@NonNull
	public static ArrayList<String> rank(@NonNull List<String> entries, int sequenceLength) {
		final ArrayList<Item> items = new ArrayList<>(entries.size());

		for (int i = 0; i < entries.size(); i++) {
			items.add(createItem(entries.get(i), i, sequenceLength));
		}

		Collections.sort(items);

		final ArrayList<String> ranked = new ArrayList<>(items.size());
		for (Item item : items) {
			ranked.add(item.entry);
		}

		return ranked;
	}


	@NonNull
	private static Item createItem(@NonNull String entry, int index, int sequenceLength) {
		final int latinEnd = TextTools.lastIndexOfLatin(entry);
		if (latinEnd < 0 || latinEnd + 1 >= entry.length()) {
			return new Item(entry, index, 3, index); // not a "reading + word" entry, leave it at the end
		}

		final String transcription = entry.substring(0, latinEnd + 1);
		final String word = entry.substring(latinEnd + 1);
		final boolean isExact = transcription.length() == sequenceLength;

		if (isExact && PREFERRED_SET.contains(transcription.toUpperCase(java.util.Locale.ROOT) + word)) {
			return new Item(entry, index, 0, index);
		}

		final int tier = isExact ? 1 : 2;
		return new Item(entry, index, tier, index + getPenalty(transcription, word));
	}


	private static int getPenalty(@NonNull String transcription, @NonNull String word) {
		final HashSet<Integer> counts = PinyinSyllables.getPossibleSyllableCounts(transcription);
		final int characters = word.codePointCount(0, word.length());

		if (counts.isEmpty() || !counts.contains(characters)) {
			return ABBREVIATION_PENALTY;
		}

		int fewest = Integer.MAX_VALUE;
		for (int count : counts) {
			fewest = Math.min(fewest, count);
		}

		return (characters - fewest) * LONG_READING_PENALTY;
	}
}
