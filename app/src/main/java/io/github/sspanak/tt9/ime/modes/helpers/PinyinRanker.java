package io.github.sspanak.tt9.ime.modes.helpers;

import androidx.annotation.NonNull;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;

import io.github.sspanak.tt9.util.TextTools;

/**
 * Customized build: puts the Chinese Pinyin words into a better order than the plain frequency order of the
 * database. The input are the dictionary entries as the database returns them, best frequency first, with the
 * transcription in front of the word, e.g. "NIMEN你们".
 *
 * The rules work on the SHAPE of the reading, so they are valid for every word, not for a few examples.
 * The classes, from the best to the worst (inside a class the order of the database stays):
 *
 *   0. Words from PREFERRED (a hand-made list for words that the frequency list rates below a rival with the
 *      same keys, e.g. 讲话 JIANGHUA / 量化 LIANGHUA).
 *   1. The reading fits the typed keys exactly, and it is cut into the FEWEST syllables, so the longest syllables
 *      win: for 5-4-2-6 "连" (LIAN) is before "立案" (LI + AN); for 2-4-2-6 "变" (BIAN) before "彼岸" (BI + AN).
 *   2. The reading fits exactly, but needs more syllables than the longest cut. The more needless splits, the later.
 *   3. The reading fits exactly, but it is not a whole reading: the initials "NM", "CS", "ZJL".
 *   4. Longer words that only BEGIN with the typed keys, and the keys end where a syllable ends, or right after the
 *      first letter of the next syllable: "chengs" -> CHENG + S(HI), 城市.
 *   5. Longer words, where the typed keys stop in the middle of a syllable.
 *   6. Longer words with an irregular reading (initials).
 *   7. Entries that are not "reading + word" at all.
 */
public class PinyinRanker {
	private static final int CLASS_PREFERRED = 0;
	private static final int CLASS_EXACT_LONGEST = 1;
	private static final int CLASS_EXACT_SPLIT = 2;
	private static final int CLASS_EXACT_INITIALS = 3;
	private static final int CLASS_LONGER_ALIGNED = 4;
	private static final int CLASS_LONGER_CUT = 5;
	private static final int CLASS_LONGER_INITIALS = 6;
	private static final int CLASS_UNKNOWN = 7;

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
		final int rank;
		final int detail;

		Item(String entry, int index, int rank, int detail) {
			this.entry = entry;
			this.index = index;
			this.rank = rank;
			this.detail = detail;
		}

		@Override
		public int compareTo(Item other) {
			if (rank != other.rank) return Integer.compare(rank, other.rank);
			if (detail != other.detail) return Integer.compare(detail, other.detail);
			return Integer.compare(index, other.index);
		}
	}


	/**
	 * @param entries         dictionary entries with their transcriptions, e.g. "BIAN变", in the database order
	 * @param sequenceLength  the count of the typed keys (the syllable separators are not counted)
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
			return new Item(entry, index, CLASS_UNKNOWN, 0);
		}

		final String transcription = entry.substring(0, latinEnd + 1).toUpperCase(Locale.ROOT);
		final String word = entry.substring(latinEnd + 1);
		final boolean isExact = transcription.length() == sequenceLength;

		if (isExact && PREFERRED_SET.contains(transcription + word)) {
			return new Item(entry, index, CLASS_PREFERRED, 0);
		}

		final int characters = word.codePointCount(0, word.length());
		final HashSet<Integer> counts = PinyinSyllables.getPossibleSyllableCounts(transcription);
		final boolean isWholeReading = !counts.isEmpty() && counts.contains(characters);

		if (isExact) {
			if (!isWholeReading) {
				return new Item(entry, index, CLASS_EXACT_INITIALS, 0);
			}

			int fewest = Integer.MAX_VALUE;
			for (int count : counts) {
				fewest = Math.min(fewest, count);
			}

			final int splits = characters - fewest;
			return new Item(entry, index, splits == 0 ? CLASS_EXACT_LONGEST : CLASS_EXACT_SPLIT, splits);
		}

		if (!isWholeReading) {
			return new Item(entry, index, CLASS_LONGER_INITIALS, 0);
		}

		return new Item(entry, index, isAligned(transcription, characters, sequenceLength) ? CLASS_LONGER_ALIGNED : CLASS_LONGER_CUT, 0);
	}


	/**
	 * True when the typed keys end exactly where a syllable ends ("lian" in LIAN+XI), or one letter later,
	 * which is the first letter of the next syllable ("chengs" in CHENG+SHI).
	 */
	private static boolean isAligned(@NonNull String transcription, int characters, int typedKeys) {
		final ArrayList<Integer> ends = PinyinSyllables.getSyllableEnds(transcription, characters);
		if (ends == null) {
			return false;
		}

		return ends.contains(typedKeys) || ends.contains(typedKeys - 1);
	}
}
