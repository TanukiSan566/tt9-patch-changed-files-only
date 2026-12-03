package io.github.sspanak.tt9.ui.tray;

import android.content.Context;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.PorterDuff;
import android.graphics.drawable.Drawable;
import android.os.Handler;
import android.os.Looper;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.recyclerview.widget.DefaultItemAnimator;
import androidx.recyclerview.widget.DividerItemDecoration;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import java.util.ArrayList;
import java.util.List;

import io.github.sspanak.tt9.R;
import io.github.sspanak.tt9.languages.Language;
import io.github.sspanak.tt9.preferences.settings.SettingsStore;
import io.github.sspanak.tt9.ui.Vibration;
import io.github.sspanak.tt9.ui.main.ResizableMainView;
import io.github.sspanak.tt9.util.Text;
import io.github.sspanak.tt9.util.TextTools;
import io.github.sspanak.tt9.util.chars.Characters;
import io.github.sspanak.tt9.util.sys.Clipboard;

public class SuggestionsBar {
	public static final String CLIPBOARD_SUGGESTION_SUFFIX = "\u200B...\u200B";
	public static final String SHOW_GROUP_0_SUGGESTION = "(…\u200A)";
	public static final String SHOW_GROUP_1_SUGGESTION = "(…\u200B)";
	private static final int SUGGESTIONS_PAGE_SIZE = 5;

	private final String SHOW_MORE_SUGGESTION = "(...)";
	private final String STEM_SUFFIX = "… +";
	private final String STEM_VARIATION_PREFIX = "…";
	private final String STEM_PUNCTUATION_VARIATION_PREFIX = "​";
	@NonNull private String stem = "";

	private int defaultBackgroundColor = Color.TRANSPARENT;
	private int backgroundColor;
	private int suggestionSeparatorColor;


	private boolean containsOnlyGuesses = false;
	private int lastScrollIndex = 0;
	private int selectedIndex = 0;
	@Nullable private List<String> suggestions = new ArrayList<>();
	@NonNull private final List<String> visibleSuggestions = new ArrayList<>();

	private final DefaultItemAnimator animator = new DefaultItemAnimator();
	@NonNull private final Runnable onItemClick;
	@NonNull private final Runnable onItemLongClick;
	@Nullable private final RecyclerView mView;
	private final SettingsStore settings;
	private SuggestionsAdapter mSuggestionsAdapter;
	private Vibration vibration;

	private final Handler displayHandler = new Handler(Looper.getMainLooper());
	@Nullable private PinyinBar pinyinBar;

	// Customized build: fixed pages. When "paged" is on (the Pinyin row is shown), the words are cut into pages
	// that fit the width of the bar, and only one page is displayed at a time. Pages are never scrolled.
	// pageStarts holds the index of the first word of every page.
	private boolean paged = false;
	private boolean pagesDirty = true;
	private int pagesWidth = -1;
	private int shownPage = -1;
	@NonNull private final ArrayList<Integer> pageStarts = new ArrayList<>();
	@NonNull private final Paint measurePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
	@Nullable private Runnable onSelectionChanged;
	private int lastLayoutWidth = -1;


	public SuggestionsBar(@NonNull SettingsStore settings, @NonNull ResizableMainView mainView, @NonNull Runnable onItemClick, @NonNull Runnable onItemLongClick) {
		this.onItemClick = onItemClick;
		this.onItemLongClick = onItemLongClick;
		this.settings = settings;

		mView = mainView.getView() != null ? mainView.getView().findViewById(R.id.suggestions_bar) : null;
		pinyinBar = mainView.getView() != null ? new PinyinBar(settings, mainView.getView()) : null;
		if (mView != null) {
			Context context = mainView.getView().getContext();

			mView.setLayoutManager(new LinearLayoutManager(context, RecyclerView.HORIZONTAL, false));

			initDataAdapter(context);
			initSeparator(context);
			configureAnimation();
			setVisible(settings.getShowSuggestions());
			vibration = new Vibration(settings, mView);

			// the width of the bar is known only after the layout, and it changes on rotation, so the pages follow it
			mView.addOnLayoutChangeListener((v, left, top, right, bottom, oldLeft, oldTop, oldRight, oldBottom) -> {
				final int width = right - left;
				if (width != lastLayoutWidth) {
					lastLayoutWidth = width;
					if (isPaged()) {
						refreshPages();
					}
				}
			});
		}
	}


	private void configureAnimation() {
		if (mView == null) {
			return;
		}

		animator.setMoveDuration(SettingsStore.SUGGESTIONS_SELECT_ANIMATION_DURATION);
		animator.setChangeDuration(SettingsStore.SUGGESTIONS_TRANSLATE_ANIMATION_DURATION);
		animator.setAddDuration(SettingsStore.SUGGESTIONS_TRANSLATE_ANIMATION_DURATION);
		animator.setRemoveDuration(SettingsStore.SUGGESTIONS_TRANSLATE_ANIMATION_DURATION);
	}


	private void initDataAdapter(Context context) {
		if (mView == null) {
			return;
		}

		int suggestionLayout;
		if (settings.isMainLayoutNumpad()) {
			suggestionLayout = R.layout.suggestion_list_numpad;
		} else if (settings.isMainLayoutClassic()) {
			suggestionLayout = R.layout.suggestion_list_classic;
		} else {
			suggestionLayout = R.layout.suggestion_list_small;
		}

		mSuggestionsAdapter = new SuggestionsAdapter(
			context,
			(position) -> handleItemAction(position, false),
			(position) -> handleItemAction(position, true),
			suggestionLayout,
			R.id.suggestion_list_item,
			visibleSuggestions
		);

		mView.setAdapter(mSuggestionsAdapter);
		mView.setHasFixedSize(true); // Optimizes performance

		setColorScheme();
	}


	private void initSeparator(Context context) {
		if (mView == null) {
			return;
		}

		suggestionSeparatorColor = settings.getSuggestionSeparatorColor();
		// Extra XML is required instead of a ColorDrawable object, because setting the highlight color
		// erases the borders defined using the ColorDrawable.
		Drawable separatorDrawable = ContextCompat.getDrawable(context, R.drawable.suggestion_separator);
		if (separatorDrawable == null) {
			return;
		}

		separatorDrawable.setColorFilter(suggestionSeparatorColor, PorterDuff.Mode.SRC_ATOP);

		DividerItemDecoration separator = new DividerItemDecoration(mView.getContext(), RecyclerView.HORIZONTAL);
		separator.setDrawable(separatorDrawable);

		int decorations = mView.getItemDecorationCount();
		if (decorations > 0) {
			mView.removeItemDecorationAt(decorations - 1);
		}
		mView.addItemDecoration(separator);
	}


	public void setVisible(boolean yes) {
		if (mView != null) {
			mView.setVisibility(yes ? View.VISIBLE : View.INVISIBLE);
		}
	}


	public boolean isEmpty() {
		return visibleSuggestions.isEmpty();
	}


	public boolean containsOnlyGuesses() {
		return containsOnlyGuesses && suggestions != null && !suggestions.isEmpty();
	}


	public boolean containsStem() {
		return !stem.isEmpty();
	}


	public int getCurrentIndex() {
		return selectedIndex;
	}


	@NonNull
	public String get(int id) {
		String suggestion = getRaw(id);

		// clipboard abbreviated suggestion
		if (suggestion.endsWith(CLIPBOARD_SUGGESTION_SUFFIX) && suggestions != null) {
			suggestion = Clipboard.get(suggestions.size() - id - 1);
		}

		// show more...
		if (suggestion.equals(SHOW_MORE_SUGGESTION) || suggestion.equalsIgnoreCase(SHOW_GROUP_1_SUGGESTION) || suggestion.equalsIgnoreCase(SHOW_GROUP_0_SUGGESTION)) {
			return Characters.PLACEHOLDER;
		}

		// single char
		if (suggestion.equals(Characters.NEW_LINE)) return "\n";
		if (suggestion.equals(Characters.TAB)) return "\t";

		suggestion = suggestion.replace(Characters.ZWNJ_GRAPHIC, Characters.ZWNJ);
		suggestion = suggestion.replace(Characters.ZWJ_GRAPHIC, Characters.ZWJ);
		if (suggestion.length() == 1) return suggestion;


		// combined with "... +"
		int endIndex = suggestion.indexOf(STEM_SUFFIX);
		endIndex = endIndex == -1 ? suggestion.length() : endIndex;

		// "..." prefix
		int startIndex = 0;
		String[] prefixes = {STEM_VARIATION_PREFIX, STEM_PUNCTUATION_VARIATION_PREFIX, Characters.COMBINING_BASE};
		for (String prefix : prefixes) {
			int prefixIndex = suggestion.indexOf(prefix) + 1;
			if (prefixIndex < endIndex) { // do not match the prefix chars when they are part of STEM_SUFFIX
				startIndex = Math.max(startIndex, prefixIndex);
			}
    }

		if (startIndex == 0 && endIndex == suggestion.length()) {
			return suggestion;
		}

		return stem + suggestion.substring(startIndex, endIndex);
	}


	@NonNull
	public String getRaw(int id) {
		final int index = containsStem() ? id - 1 : id;
		if (index < 0 || suggestions == null || index >= suggestions.size()) {
			return "";
		}

		return suggestions.get(index);
	}


	public void setRTL(boolean yes) {
		if (mView != null) {
			mView.setLayoutDirection(yes ? View.LAYOUT_DIRECTION_RTL : View.LAYOUT_DIRECTION_LTR);
		}
	}


	public void addMany(@NonNull List<String> extra, boolean append) {
		if (extra.isEmpty()) {
			return;
		}

		if (suggestions == null || suggestions.isEmpty()) {
			setMany(extra, 0, false);
			containsOnlyGuesses = true;
			return;
		} else {
			containsOnlyGuesses = false;
		}

		final List<String> firstList = append ? suggestions : extra;
		final List<String> secondList = append ? extra : suggestions;
		final ArrayList<String> combined = new ArrayList<>(extra.size() + suggestions.size());

		combined.addAll(firstList);

		for (String s : secondList) {
			if (!firstList.contains(s)) {
				combined.add(s);
			}
		}

		setMany(combined, 0, false);
	}


	public void setMany(@Nullable List<String> newSuggestions, int initialSel, boolean containsGenerated) {
		if ((suggestions == null || suggestions.isEmpty()) && (newSuggestions == null || newSuggestions.isEmpty())) {
			return;
		}

		containsOnlyGuesses = false;
		suggestions = newSuggestions;
		selectedIndex = newSuggestions == null || newSuggestions.isEmpty() ? 0 : Math.max(initialSel, 0);

		visibleSuggestions.clear();
		setStem(newSuggestions, containsGenerated);

		boolean onlySpecialChars = newSuggestions != null && !newSuggestions.isEmpty() && !(new Text(newSuggestions.get(0)).isAlphabetic());
		addManyVisible(newSuggestions, mView == null || onlySpecialChars || paged ? Integer.MAX_VALUE : SettingsStore.SUGGESTIONS_MAX);

		selectedIndex = Math.max(Math.min(selectedIndex, visibleSuggestions.size() - 1), 0);

		if (pinyinBar != null && (newSuggestions == null || newSuggestions.isEmpty())) {
			pinyinBar.set(null, -1);
		}

		render();
	}


	/**
	 * Customized build: the row of Pinyin sounds above the words. It is available only in some layouts.
	 */
	public boolean hasSoundRow() {
		return pinyinBar != null && pinyinBar.isAvailable();
	}


	public void setSoundRow(@Nullable List<String> sounds, int selected) {
		if (pinyinBar != null) {
			pinyinBar.set(sounds, selected);
			updatePageArrows(); // the arrows have just been shown, so they must get their page numbers now
			if (isPaged()) {
				refreshPages(); // the arrows take some width, so the pages may have changed
			}
		}
	}


	/**
	 * Customized build: turns the fixed pages on or off. They are for the Pinyin, where the sounds row and the
	 * page arrows are shown. Must be called before the words are set.
	 */
	public void setPaged(boolean yes) {
		if (paged != yes) {
			paged = yes;
			pagesDirty = true;
			shownPage = -1;
			if (mSuggestionsAdapter != null && !yes) {
				mSuggestionsAdapter.setWindow(0, -1);
			}
		}
	}


	/**
	 * Customized build: called every time the selected word changes by scrolling. The Pinyin row uses it to
	 * highlight the sound of the selected word.
	 */
	public void setOnSelectionChanged(@Nullable Runnable listener) {
		onSelectionChanged = listener;
	}


	private void notifySelectionChanged() {
		if (onSelectionChanged != null) {
			onSelectionChanged.run();
		}
	}


	public void flashArrow(boolean left) {
		if (pinyinBar != null) {
			pinyinBar.flashArrow(left);
		}
	}


	public void setSelectionVisible(boolean visible) {
		if (mSuggestionsAdapter != null) {
			mSuggestionsAdapter.setSelectionVisible(visible);
		}
	}


	private void setStem(List<String> newSuggestions, boolean containsGenerated) {
		if (newSuggestions == null || newSuggestions.size() < 2) {
			stem = "";
			return;
		}

		stem = containsGenerated && newSuggestions.get(0).length() > 1 ? newSuggestions.get(0).substring(0, newSuggestions.get(0).length() - 1) : "";

		// Do not modify single letter + punctuation, such as "j'" or "l'". They look better as they are.
		stem = (stem.length() == 1 && newSuggestions.get(0).length() == 2 && !Character.isAlphabetic(newSuggestions.get(0).charAt(1))) ? "" : stem;

		// If no other suggestion contains the stem, it makes no sense to separate them and display:
		// "STEM" + "one-suggestion". It is only useful when there are multiple suggestions with the
		// same stem.
		boolean onlyOneContainsStem = true;
		for (int i = 1; i < newSuggestions.size(); i++) {
			if (newSuggestions.get(i).contains(stem)) {
				onlyOneContainsStem = false;
				break;
			}
		}
		stem = onlyOneContainsStem ? "" : stem;

		if (!stem.isEmpty() && !newSuggestions.contains(stem)) {
			visibleSuggestions.add(stem + STEM_SUFFIX);
			selectedIndex++;
		}
	}


	public void setTextCase(@NonNull Language language, int textCase) {
		if (suggestions == null || suggestions.isEmpty()) {
			return;
		}

		final ArrayList<String> copy = new ArrayList<>(suggestions);
		copy.replaceAll(text -> new Text(language, text).toTextCase(textCase));
		final boolean onlyGuesses = containsOnlyGuesses();
		setMany(copy, selectedIndex, onlyGuesses);
		containsOnlyGuesses = onlyGuesses;
	}


	/**
	 * Adds suggestions to the list displayed on the screen. By default, they should be limited
	 * for performance reasons, hence the "limit" parameter. When they are too many, the SHOW_MORE_SUGGESTION,
	 * will be displayed at the end.
	 */
	private void addManyVisible(List<String> newSuggestions, int limit) {
		if (newSuggestions == null) {
			return;
		}

		for (int i = 0, end = Math.min(limit, newSuggestions.size()); i < end; i++) {
			addVisible(newSuggestions.get(i));
		}

		if (newSuggestions.size() > limit) {
			visibleSuggestions.add(SHOW_MORE_SUGGESTION);
		}
	}


	private void addVisible(@NonNull String suggestion) {
		// shorten the stem variations
		if (!stem.isEmpty() && suggestion.length() == stem.length() + 1 && suggestion.toLowerCase().startsWith(stem.toLowerCase())) {
			String trimmedSuggestion = suggestion.substring(stem.length());
			char firstChar = trimmedSuggestion.charAt(0);

			String prefix = Character.isAlphabetic(firstChar) && !Characters.isCombiningPunctuation(firstChar) ? STEM_VARIATION_PREFIX : STEM_PUNCTUATION_VARIATION_PREFIX;
			prefix = Characters.isFathatan(firstChar) ? " " : prefix; // Fix incorrect display of Fathatan without a base character. It is a combining character, but since it is a letter, we must include a base character not to break it, with a "..." prefix
			visibleSuggestions.add(prefix + formatUnreadableSuggestion(trimmedSuggestion));
			return;
		}

		visibleSuggestions.add(formatUnreadableSuggestion(suggestion));
	}


	private void render() {
		if (mView == null) {
			return;
		}

		final boolean isVisible = mView.getVisibility() == View.VISIBLE;

		if (isVisible) {
			setBackground(false);
			mSuggestionsAdapter.setTextSize(settings.getSuggestionFontScale());

			boolean smooth = settings.getSuggestionSmoothScroll() && visibleSuggestions.size() <= SettingsStore.SUGGESTIONS_MAX + 1;
			mView.setItemAnimator(smooth ? animator : null);
		}

		mSuggestionsAdapter.resetItems(selectedIndex);
		pagesDirty = true;
		if (isPaged()) {
			showSelectedPage();
		} else {
			shownPage = -1;
			mSuggestionsAdapter.setWindow(0, -1);
			if (isVisible && selectedIndex > 0) {
				mView.scrollToPosition(selectedIndex);
			}
		}

		updatePageArrows();
	}


	/**
	 * If addManyVisible() constrained the visible suggestions, the end of the list will contain
	 * the SHOW_MORE_SUGGESTION. This method will remove the SHOW_MORE_SUGGESTION, prepare
	 * all hidden suggestions for displaying, and will scroll correctly to the new visible suggestion.
	 * After that, you must call render(), to visualize the changes.
	 */
	private boolean appendHiddenSuggestionsIfNeeded(boolean scrollBack) {
		if (mView == null || selectedIndex < 0 || selectedIndex >= visibleSuggestions.size() || !visibleSuggestions.get(selectedIndex).equals(SHOW_MORE_SUGGESTION)) {
			return false;
		}

		visibleSuggestions.clear();
		addManyVisible(suggestions, Integer.MAX_VALUE);
		selectedIndex = scrollBack || selectedIndex >= visibleSuggestions.size() ? visibleSuggestions.size() - 1 : selectedIndex;
		selectedIndex = Math.max(selectedIndex, 0);

		return true;
	}


	private String formatUnreadableSuggestion(String suggestion) {
		if (TextTools.isCombining(suggestion)) {
			return Characters.COMBINING_BASE + suggestion;
		}

		return switch (suggestion) {
			case "\n" -> Characters.NEW_LINE;
			case "\t" -> Characters.TAB;
			case Characters.ZWJ -> Characters.ZWJ_GRAPHIC;
			case Characters.ZWNJ -> Characters.ZWNJ_GRAPHIC;
			default -> suggestion;
		};
	}


	public void scrollToSuggestion(int increment) {
		if (visibleSuggestions.size() <= 1) {
			return;
		}

		calculateScrollIndex(increment);
		if (appendHiddenSuggestionsIfNeeded(increment < 0)) {
			render();
		}
		scrollToSelected();
	}


	/**
	 * Customized build: jumps one "page" forward (the "Down" key). When already at the end of the list,
	 * it goes back to the first suggestion.
	 */
	public void scrollToSuggestionPage() {
		if (visibleSuggestions.size() <= 1) {
			return;
		}

		if (isPaged()) {
			ensurePages();
			final int page = pageOf(selectedIndex);
			selectedIndex = pageStarts.get(page + 1 < pageStarts.size() ? page + 1 : 0);
			scrollToSelected();
			return;
		}

		final int first = containsStem() ? 1 : 0;
		final int last = visibleSuggestions.size() - 1;
		final int target = selectedIndex >= last ? first : Math.min(selectedIndex + SUGGESTIONS_PAGE_SIZE, last);

		calculateScrollIndex(target - selectedIndex);
		if (appendHiddenSuggestionsIfNeeded(false)) {
			render();
		}
		scrollToSelected();
	}


	/**
	 * Customized build: true when there is a previous "page" to go back to (the "Up" key). On the
	 * first page, this is false, so the "Up" key can start the Pinyin (sound) selection instead.
	 */
	public boolean canScrollToSuggestionPagePrevious() {
		if (visibleSuggestions.size() <= 1) {
			return false;
		}

		if (isPaged()) {
			ensurePages();
			return pageOf(selectedIndex) > 0;
		}

		final int first = containsStem() ? 1 : 0;
		return selectedIndex - first >= SUGGESTIONS_PAGE_SIZE;
	}


	/**
	 * Customized build: jumps one "page" back (the "Up" key). Does nothing on the first page.
	 */
	public boolean scrollToSuggestionPagePrevious() {
		if (!canScrollToSuggestionPagePrevious()) {
			return false;
		}

		if (isPaged()) {
			selectedIndex = pageStarts.get(pageOf(selectedIndex) - 1);
			scrollToSelected();
			return true;
		}

		final int first = containsStem() ? 1 : 0;
		final int target = Math.max(selectedIndex - SUGGESTIONS_PAGE_SIZE, first);

		calculateScrollIndex(target - selectedIndex);
		scrollToSelected();
		return true;
	}


	/******************************* FIXED PAGES *********************************/

	/**
	 * Customized build: true when the words are shown as fixed pages. The "stem" row is only for generated
	 * words, which Pinyin does not have, so with a stem the normal scrolling bar is used.
	 */
	private boolean isPaged() {
		return paged && mView != null && mSuggestionsAdapter != null && !containsStem() && !visibleSuggestions.isEmpty();
	}


	/**
	 * Customized build: the width available for the words, in pixels. It is the width of the bar without the
	 * space taken by the arrows (they are the padding of the bar, see PinyinBar).
	 */
	private int getPageWidth() {
		if (mView == null) {
			return 0;
		}

		final float density = mView.getResources().getDisplayMetrics().density;
		int width = mView.getWidth();
		if (width <= 0) {
			// not laid out yet: use the screen, the layout listener will correct it as soon as the width is known
			width = mView.getResources().getDisplayMetrics().widthPixels;
		}

		// a small safety margin, so that the last word of the page is never cut off
		return Math.round(width - mView.getPaddingLeft() - mView.getPaddingRight() - 6 * density);
	}


	/**
	 * Customized build: the width one word takes on the screen: the text, the padding at both sides and the separator.
	 */
	private float measureWord(@NonNull String word) {
		final android.content.res.Resources resources = mView.getResources();
		final float density = resources.getDisplayMetrics().density;
		measurePaint.setTextSize(resources.getDimension(R.dimen.status_bar_text_size) * settings.getSuggestionFontScale());
		return measurePaint.measureText(word) + 2 * resources.getDimension(R.dimen.main_small_suggestion_spacing_horizontal) + density;
	}


	/**
	 * Customized build: cuts the words into pages. Every page takes as many words as fit in the width, so
	 * two-character words give short pages and single characters give long ones. Every page has at least one word.
	 */
	private void computePages() {
		pageStarts.clear();
		pagesWidth = getPageWidth();
		pagesDirty = false;

		final int total = visibleSuggestions.size();
		if (total == 0) {
			return;
		}

		float used = 0;
		for (int i = 0; i < total; i++) {
			final float itemWidth = measureWord(visibleSuggestions.get(i));
			if (i == 0 || used + itemWidth > pagesWidth) {
				pageStarts.add(i);
				used = 0;
			}

			used += itemWidth;
		}
	}


	private void ensurePages() {
		if (pagesDirty || pageStarts.isEmpty() || pagesWidth != getPageWidth()) {
			computePages();
		}
	}


	/**
	 * Customized build: the page (starting from 0) the given word is on.
	 */
	private int pageOf(int index) {
		int page = 0;
		for (int i = 0; i < pageStarts.size(); i++) {
			if (pageStarts.get(i) <= index) {
				page = i;
			} else {
				break;
			}
		}

		return page;
	}


	/**
	 * Customized build: displays the page of the selected word, with the word highlighted.
	 */
	private void showSelectedPage() {
		if (mView == null) {
			return;
		}

		ensurePages();
		if (pageStarts.isEmpty()) {
			return;
		}

		selectedIndex = Math.max(0, Math.min(selectedIndex, visibleSuggestions.size() - 1));
		shownPage = pageOf(selectedIndex);
		final int start = pageStarts.get(shownPage);
		final int end = shownPage + 1 < pageStarts.size() ? pageStarts.get(shownPage + 1) : visibleSuggestions.size();

		mSuggestionsAdapter.setWindow(start, end);
		mSuggestionsAdapter.setSelection(selectedIndex);
		mView.scrollToPosition(0);
	}


	/**
	 * Customized build: the width has changed (rotation, arrows, font): cut the pages again and keep the same word selected.
	 * The arrows show the page numbers, and their width changes the width of the words, so this is done twice at most.
	 */
	private void refreshPages() {
		if (!isPaged()) {
			return;
		}

		pagesDirty = true;
		showSelectedPage();
		updatePageArrows();

		if (pagesWidth != getPageWidth()) {
			pagesDirty = true;
			showSelectedPage();
			updatePageArrows();
		}
	}


	/**
	 * Customized build: the index of the first suggestion. The "stem" row, when there is one, is not a suggestion.
	 */
	private int getFirstIndex() {
		return containsStem() ? 1 : 0;
	}


	/**
	 * Customized build: how many pages of SUGGESTIONS_PAGE_SIZE suggestions there are, including the ones
	 * that are still hidden behind the "(...)" item.
	 */
	public int getPageCount() {
		if (isPaged()) {
			ensurePages();
			return Math.max(1, pageStarts.size());
		}

		final int total = suggestions == null ? 0 : suggestions.size();
		return Math.max(1, (total + SUGGESTIONS_PAGE_SIZE - 1) / SUGGESTIONS_PAGE_SIZE);
	}


	/**
	 * Customized build: the number of the page of the selected suggestion, starting from 1.
	 */
	public int getCurrentPage() {
		if (isPaged()) {
			ensurePages();
			return pageOf(selectedIndex) + 1;
		}

		final int page = Math.max(0, selectedIndex - getFirstIndex()) / SUGGESTIONS_PAGE_SIZE + 1;
		return Math.min(page, getPageCount());
	}


	/**
	 * Customized build: shows the page numbers on the arrows next to the words: "←1" "→2" on the first page,
	 * "←2" "→3" on the second page, and so on.
	 */
	private void updatePageArrows() {
		if (pinyinBar != null) {
			pinyinBar.setPages(visibleSuggestions.isEmpty() ? 0 : getCurrentPage(), getPageCount());
		}
	}


	/**
	 * Customized build: when the list is cut short and ends with "(...)", puts the hidden suggestions into the
	 * list, so that the last pages can be reached.
	 */
	private void showHiddenSuggestions() {
		final int last = visibleSuggestions.size() - 1;
		if (last < 0 || !visibleSuggestions.get(last).equals(SHOW_MORE_SUGGESTION)) {
			return;
		}

		selectedIndex = last;
		if (appendHiddenSuggestionsIfNeeded(false)) {
			render();
		}
	}


	/**
	 * Customized build: a long "Up". Goes to the first suggestion of the first page.
	 */
	public boolean scrollToSuggestionPageFirst() {
		if (visibleSuggestions.size() <= 1) {
			return false;
		}

		selectedIndex = getFirstIndex();
		scrollToSelected();
		return true;
	}


	/**
	 * Customized build: a long "Down". Goes to the first suggestion of the last page.
	 */
	public boolean scrollToSuggestionPageLast() {
		if (visibleSuggestions.size() <= 1) {
			return false;
		}

		if (isPaged()) {
			ensurePages();
			selectedIndex = pageStarts.get(pageStarts.size() - 1);
			scrollToSelected();
			return true;
		}

		showHiddenSuggestions();

		final int first = getFirstIndex();
		final int pages = Math.max(1, (visibleSuggestions.size() - first + SUGGESTIONS_PAGE_SIZE - 1) / SUGGESTIONS_PAGE_SIZE);
		selectedIndex = Math.min(first + (pages - 1) * SUGGESTIONS_PAGE_SIZE, visibleSuggestions.size() - 1);
		scrollToSelected();
		return true;
	}


	/**
	 * Customized build: a held "Left" or "Right". Goes to the first suggestion of the previous (-1) or the
	 * next (+1) page. It stops at the first and the last page and does not wrap around, so the user can hold
	 * the key until the end without going round in circles.
	 *
	 * @return false, when there is no such page
	 */
	public boolean scrollToSuggestionPageStep(int direction) {
		if (visibleSuggestions.size() <= 1 || direction == 0) {
			return false;
		}

		if (isPaged()) {
			ensurePages();
			final int pagedTarget = pageOf(selectedIndex) + (direction > 0 ? 1 : -1);
			if (pagedTarget < 0 || pagedTarget >= pageStarts.size()) {
				return false;
			}

			selectedIndex = pageStarts.get(pagedTarget);
			scrollToSelected();
			return true;
		}

		final int first = getFirstIndex();
		final int page = Math.max(0, selectedIndex - first) / SUGGESTIONS_PAGE_SIZE;
		final int newPage = page + (direction > 0 ? 1 : -1);
		if (newPage < 0 || newPage >= getPageCount()) {
			return false;
		}

		final int target = first + newPage * SUGGESTIONS_PAGE_SIZE;
		if (target >= visibleSuggestions.size() - 1) {
			showHiddenSuggestions();
		}

		selectedIndex = Math.min(target, visibleSuggestions.size() - 1);
		scrollToSelected();
		return true;
	}


	private void calculateScrollIndex(int increment) {
		if (visibleSuggestions.isEmpty()) {
			selectedIndex = 0;
			return;
		}

		selectedIndex = selectedIndex + increment;
		if (selectedIndex == visibleSuggestions.size()) {
			selectedIndex = containsStem() ? 1 : 0;
		} else if (selectedIndex < 0) {
			selectedIndex = visibleSuggestions.size() - 1;
		} else if (selectedIndex == 0 && containsStem()) {
			selectedIndex = visibleSuggestions.size() - 1;
		}
	}


	private void scrollToSelected() {
		if (mView == null) {
			return;
		}

		if (isPaged()) {
			// the pages are fixed: switch the page when the selection has left it, then just move the highlight
			ensurePages();
			if (pageOf(selectedIndex) != shownPage) {
				showSelectedPage();
			} else {
				mSuggestionsAdapter.setSelection(selectedIndex);
			}

			updatePageArrows();
			notifySelectionChanged();
			return;
		}

		mSuggestionsAdapter.setSelection(selectedIndex);
		updatePageArrows();
		notifySelectionChanged();

		if (settings.getSuggestionScrollingDelay() > 0) {
			displayHandler.removeCallbacksAndMessages(null);
			displayHandler.postDelayed(this::renderScroll, settings.getSuggestionScrollingDelay());
		} else {
			renderScroll();
		}
	}


	/**
	 * Tells the adapter to scroll. Always call scrollToSelected() first,
	 * to set the selected index in the adapter.
	 */
	private void renderScroll() {
		if (mView == null || mView.getVisibility() != View.VISIBLE) {
			return;
		}

		boolean smooth = settings.getSuggestionSmoothScroll() && Math.abs(selectedIndex - lastScrollIndex) < SettingsStore.SUGGESTIONS_MAX;
		mView.setItemAnimator(smooth ? animator : null);
		mView.scrollToPosition(containsStem() && selectedIndex == 1 ? 0 : selectedIndex);
		lastScrollIndex = selectedIndex;
	}


	/**
	 * setColorScheme
	 * Changes the suggestion colors according to the current color scheme.
	 */
	public void setColorScheme() {
		if (mView == null) {
			return;
		}

		defaultBackgroundColor = settings.getKeyboardBackground();
		mSuggestionsAdapter.setColorDefault(settings.getKeyboardTextColor());
		mSuggestionsAdapter.setColorHighlight(settings.getSuggestionSelectedColor());
		mSuggestionsAdapter.setBackgroundHighlight(settings.getSuggestionSelectedBackground());
		suggestionSeparatorColor = settings.getSuggestionSeparatorColor();
		initSeparator(mView.getContext());

		setBackground(true);
	}


	/**
	 * setBackground
	 * Makes the background transparent, when there are no suggestions and theme-colored,
	 * when there are suggestions.
	 */
	private void setBackground(boolean force) {
		if (mView == null) {
			return;
		}

		boolean mustChange = (
			(backgroundColor == Color.TRANSPARENT && !visibleSuggestions.isEmpty()) ||
			(backgroundColor == defaultBackgroundColor && visibleSuggestions.isEmpty())
		);

		if (force || mustChange) {
			backgroundColor = visibleSuggestions.isEmpty() ? Color.TRANSPARENT : defaultBackgroundColor;
			mView.setBackgroundColor(backgroundColor);
		}
	}

	/**
	 * handleItemClick
	 * Passes through suggestion selected using the touchscreen.
	 */
	private void handleItemAction(int position, boolean isLongClick) {
		if (containsStem() && position == 0) {
			return;
		}

		vibration.vibrate();
		selectedIndex = position;
		if (appendHiddenSuggestionsIfNeeded(false)) {
			render();
		} else if (isLongClick) {
			onItemLongClick.run();
		} else {
			onItemClick.run();
		}
	}
}
