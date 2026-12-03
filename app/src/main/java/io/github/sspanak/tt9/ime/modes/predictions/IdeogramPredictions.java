package io.github.sspanak.tt9.ime.modes.predictions;

import androidx.annotation.NonNull;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.function.Predicate;
import java.util.function.UnaryOperator;

import io.github.sspanak.tt9.db.DataStore;
import io.github.sspanak.tt9.languages.Language;
import io.github.sspanak.tt9.languages.exceptions.InvalidLanguageCharactersException;
import io.github.sspanak.tt9.preferences.settings.SettingsStore;
import io.github.sspanak.tt9.util.TextTools;

public class IdeogramPredictions extends WordPredictions {
	private boolean isTranscriptionFilterAllowed = false;
	private boolean areTranscriptionsRanked = false; // Customized build: set by rankTranscriptions(), see sortSounds()
	private String lastTypedWord = "";
	@NonNull protected ArrayList<String> transcriptions = new ArrayList<>();
	@NonNull protected ArrayList<String> lastTranscriptions = new ArrayList<>();


	public IdeogramPredictions(SettingsStore settings) {
		super(settings);
		minWords = 1;
		onlyExactMatches = true;

		// Prevent incorrect ordering of words that have the same sequence, but different character lengths.
		// In East Asian languages, we almost always want exact matches, so anything that appears longer, is
		// usually only spelled longer, not that it contains more sounds.
		// For example, "KONO" = "この" and "九". "九" must not come before "この", because it is shorter.
		orderWordsByLength = false;
	}


	@Override
	public Predictions setLanguage(@NonNull Language language) {
		isTranscriptionFilterAllowed = language.hasTranscriptionsEmbedded();
		return super.setLanguage(language);
	}


	@Override
	public void load() {
		if (digitSequence.isEmpty()) {
			transcriptions.clear();
		}
		super.load();
	}


	@Override
	protected void onDbWords(ArrayList<String> dbWords, boolean isRetryAllowed) {
		lastTranscriptions = new ArrayList<>(transcriptions); // backup in case of auto-accept, so that we can still find previous transcriptions
		transcriptions = onlyExactMatches ? reduceFuzzyMatches(dbWords, SettingsStore.SUGGESTIONS_MAX) : dbWords;
		areTranscriptionsRanked = false;
		words = new ArrayList<>(transcriptions);
		areThereDbWords = !words.isEmpty();
		if (!areThereDbWords) {
			onNoWords();
		}

		onWordsChanged.run();
	}


	/**
	 * Here we don't need to generate a new digit sequence, because either the word was an exact search
	 * match (the digit sequence is the current one), or it was a fuzzy match (a longer sequence), that
	 * must not cause a frequency change, because it belongs to a different position group.
	 */
	public void onAcceptIdeogram(String word) throws InvalidLanguageCharactersException {
		super.onAccept(getTranscription(word) + word, digitSequence);
	}


	protected void onNoWords() {
		if (digitSequence.length() == 1) {
			transcriptions = generateWordVariations(null);
			words = new ArrayList<>(transcriptions);
		}
	}


	@Override
	@NonNull
	protected String getPenultimateWord(@NonNull String currentWord) {
		final int lastWordLength = lastTypedWord.length();
		if (lastWordLength == 0) {
			return "";
		}

		final int currentWordLength = currentWord.length();
		final int requiredTextLength = currentWordLength + lastWordLength;
		String text = beforeCursor.toString();
		text = text.length() <= requiredTextLength ? text : text.substring(text.length() - requiredTextLength);
		final int textLength = text.length();
		if (textLength == 0) {
			return "";
		}

		if (text.endsWith(currentWord) && textLength > currentWordLength) {
			text = text.substring(0, textLength - currentWordLength);
		}

		return text.contains(lastTypedWord) ? lastTypedWord : "";
	}


	/**
	 * Tries to do a best guess what is the previous word and pairs it with the incoming one. Guessing
	 * is because East Asian languages do not have spaces between words, so we try to match the
	 * last typed or just give up.
	 */
	@Override
	protected void pairWithPreviousWord(@NonNull String word, @NonNull String sequence) {
		if (language.hasSpaceBetweenWords()) {
			super.pairWithPreviousWord(word, sequence);
			return;
		}

		if (!settings.getPredictWordPairs() || sequence.length() != digitSequence.length()) {
			return;
		}

		int latinEnd = TextTools.lastIndexOfLatin(word);
		String nativeWord = latinEnd < 0 || latinEnd >= word.length() ? word : word.substring(latinEnd + 1);

		if (lastTypedWord.isEmpty() || (!words.isEmpty() && nativeWord.equals(words.get(0)))) {
			lastTypedWord = nativeWord;

			return;
		}

		String previousWord = getPenultimateWord(nativeWord);
		if (previousWord.equals(lastTypedWord)) {
			DataStore.addWordPair(language, previousWord, nativeWord, sequence);
		}

		lastTypedWord = nativeWord;
	}


	/**
	 * Keeps all exact matches and the first n fuzzy matches. Unlike Latin- or Cyrillic-based languages,
	 * ideograms do not "start with" a sequence of characters, so fuzzy matches have little value.
	 * Just keep some of them, in case there are no exact matches.
	 */
	@NonNull
	public ArrayList<String> reduceFuzzyMatches(ArrayList<String> allWords, int maxWords) {
		if (allWords.isEmpty()) {
			return allWords;
		}

		ArrayList<String> shortWords = new ArrayList<>();
		final int MAX_LENGTH = Math.max(digitSequence.length() + 1, allWords.get(0).length());

		for (int i = 0, longWords = 0, end = allWords.size(); i < end; i++) {
			String word = allWords.get(i);
			int trueLength = isTranscriptionFilterAllowed ? TextTools.lastIndexOfLatin(word) : word.length();

			if (trueLength < MAX_LENGTH) {
				shortWords.add(word);
			}

			if (trueLength >= MAX_LENGTH && longWords <= maxWords) {
				longWords++;
				shortWords.add(word);
			}
		}

		return shortWords;
	}


	/**
	 * Removes the native words and keeps only the unique transcriptions. Directly modifies the words
	 * list, but the original is preserved in this.transcriptions.
	 * Example operation: [SHIWU食物, SHIWU事物, SHIWU事务, SHIZU十足] -> [SHIWU, SHIZU]
	 */
	public void stripNativeWords() {
		if (!areThereDbWords) {
			return;
		}

		words = sortSounds();
	}


	/**
	 * Does the actual stripping of the native word from the transcription for stripNativeWords().
	 */
	protected String stripNativeWord(@NonNull String dbTranscription) {
		int firstNative = TextTools.lastIndexOfLatin(dbTranscription) + 1;
		return firstNative < 1 || firstNative >= dbTranscription.length() ? dbTranscription : dbTranscription.substring(0, firstNative);
	}


	/**
	 * Removes the Latin transcriptions from native words. Directly modifies the words list, but the
	 * original is preserved in this.transcriptions.
	 * Example operation: [SHIWU食物, SHIZU十足] -> [食物, 十足]
	 */
	public void stripTranscriptions() {
		if (!areThereDbWords) {
			return;
		}

		ArrayList<String> newWords = new ArrayList<>(transcriptions.size());
		for (int i = 0; i < transcriptions.size(); i++) {
			String transcription = transcriptions.get(i);
			int firstNative = TextTools.lastIndexOfLatin(transcription) + 1;
			newWords.add(firstNative >= transcription.length() ? transcription : transcription.substring(firstNative));
		}

		words = newWords;
	}


	/**
	 * Similar to "stripNativeWords()", but finds and returns the transcription of the given word.
	 * In case of an auto-accept, the `transcriptions` would be empty, so we check the `lastTranscriptions`.
	 * If no transcription is found, an empty string is returned.
	 */
	@NonNull
	public String getTranscription(@NonNull String word) {
		String transcription = getTranscription(word, transcriptions);
		return transcription.isEmpty() ? getTranscription(word, lastTranscriptions) : transcription;
	}


	@NonNull
	private String getTranscription(@NonNull String word, @NonNull ArrayList<String> transcriptionList) {
		for (String w : transcriptionList) {
			if (w.endsWith(word)) {
				return w.replace(word, "");
			}
		}

		return "";
	}


	/**
	 * Customized build: keeps only the words, for which the given test is true. The test receives the
	 * word with its transcription in front, e.g. "BIAN币安". When nothing passes, the list is left
	 * as-is, so a wrong hint never leaves the user without any words.
	 */
	/**
	 * Customized build: all the different sounds of the current words. The ones that fit the pressed keys
	 * exactly come first.
	 */
	@NonNull
	public ArrayList<String> getSoundList() {
		return sortSounds();
	}


	/**
	 * Customized build: the different sounds of the current words. The ones that fit the pressed keys exactly
	 * (e.g. "DA", "FA" for 3-2) come first, then the longer ones that only begin with them (e.g. "DAI", "FAN").
	 * When the words have been ranked (Chinese Pinyin), the sounds of the better words come first inside
	 * each length, so the whole readings stay before the initials such as "CS". Otherwise it is alphabetical.
	 */
	@NonNull
	private ArrayList<String> sortSounds() {
		final LinkedHashSet<String> unique = new LinkedHashSet<>();
		for (String entry : transcriptions) {
			unique.add(stripNativeWord(entry));
		}

		final ArrayList<String> list = new ArrayList<>(unique);
		if (areTranscriptionsRanked) {
			Collections.sort(list, (a, b) -> Integer.compare(a.length(), b.length())); // stable: keeps the rank order
		} else {
			Collections.sort(list, (a, b) -> a.length() != b.length() ? Integer.compare(a.length(), b.length()) : a.compareTo(b));
		}

		return list;
	}


	/**
	 * Customized build: the sound of the word at the given position of the shown words. The position is only a
	 * hint: when it does not fit (a stem row, a filtered list), the first word that looks the same is used.
	 */
	@NonNull
	public String getSoundOfWord(int index, @NonNull String word) {
		if (word.isEmpty()) {
			return "";
		}

		// A word can have several readings, e.g. "行" XING / HANG, and then it is in the list several times.
		// The 1st shown copy gets the 1st reading, the 2nd copy gets the 2nd one, and so on.
		int occurrence = 0;
		if (index >= 0 && index < words.size() && word.equals(words.get(index))) {
			for (int i = 0; i < index; i++) {
				if (word.equals(words.get(i))) {
					occurrence++;
				}
			}
		}

		String first = "";
		int seen = 0;
		for (String entry : transcriptions) {
			if (!word.equals(getNativePart(entry))) {
				continue;
			}

			final String sound = stripNativeWord(entry);
			if (first.isEmpty()) {
				first = sound;
			}

			if (seen == occurrence) {
				return sound;
			}

			seen++;
		}

		return first;
	}


	/**
	 * Customized build: the word without its transcription: "FA发" -> "发".
	 */
	@NonNull
	private String getNativePart(@NonNull String entry) {
		final int firstNative = TextTools.lastIndexOfLatin(entry) + 1;
		return firstNative < 1 || firstNative >= entry.length() ? entry : entry.substring(firstNative);
	}


	/**
	 * Customized build: displays only the words that have the given sound. Does nothing, if there are none.
	 */
	public void showTranscription(@NonNull String sound) {
		if (!areThereDbWords) {
			return;
		}

		final ArrayList<String> shown = new ArrayList<>();
		for (String entry : transcriptions) {
			if (sound.equals(stripNativeWord(entry))) {
				final int firstNative = TextTools.lastIndexOfLatin(entry) + 1;
				shown.add(firstNative >= entry.length() ? entry : entry.substring(firstNative));
			}
		}

		if (!shown.isEmpty()) {
			words = shown;
		}
	}


	public void filterTranscriptions(@NonNull Predicate<String> keep) {
		if (!areThereDbWords) {
			return;
		}

		final ArrayList<String> kept = new ArrayList<>(transcriptions.size());
		for (String word : transcriptions) {
			if (keep.test(word)) {
				kept.add(word);
			}
		}

		if (!kept.isEmpty()) {
			transcriptions = kept;
			words = new ArrayList<>(kept);
		}
	}


	/**
	 * Customized build: puts the transcribed words in a new order. The ranker gets the entries with their
	 * transcriptions in front, e.g. "NIMEN你们", and must return the same entries, only reordered.
	 */
	public void rankTranscriptions(@NonNull UnaryOperator<ArrayList<String>> ranker) {
		if (!areThereDbWords || transcriptions.size() < 2) {
			return;
		}

		final ArrayList<String> ranked = ranker.apply(new ArrayList<>(transcriptions));
		if (ranked.size() == transcriptions.size()) {
			transcriptions = ranked;
			words = new ArrayList<>(ranked);
			areTranscriptionsRanked = true;
		}
	}


	public void orderByPairs() {
		final ArrayList<String> snapshot = words;
		words = rearrangeByPairFrequency(snapshot);
	}
}
