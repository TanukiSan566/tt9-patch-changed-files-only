package io.github.sspanak.tt9.ui.tray;

import android.annotation.SuppressLint;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import java.util.ArrayList;
import java.util.List;

import io.github.sspanak.tt9.R;
import io.github.sspanak.tt9.preferences.settings.SettingsStore;

/**
 * Customized build: the row with the Pinyin sounds, displayed above the words, for example:
 * "bian  biao  chao  chan". The selected sound is highlighted. It exists only in the small layout.
 */
public class PinyinBar {
	@Nullable private final RecyclerView view;
	@NonNull private final SettingsStore settings;
	@NonNull private final ArrayList<String> items = new ArrayList<>();
	private int selected = -1;
	private final SoundsAdapter adapter = new SoundsAdapter();
	@Nullable private final TextView arrowLeft;
	@Nullable private final TextView arrowRight;
	@Nullable private final RecyclerView wordList;
	private boolean arrowsVisible = false;

	// Customized build: the page numbers shown on the arrows. 0 means "unknown", then the plain triangles are shown.
	private int pageCurrent = 0;
	private int pageTotal = 0;
	@Nullable private CharSequence defaultLeftText = null;
	@Nullable private CharSequence defaultRightText = null;


	public PinyinBar(@NonNull SettingsStore settings, @NonNull View root) {
		this.settings = settings;
		view = root.findViewById(R.id.pinyin_bar);
		arrowLeft = root.findViewById(R.id.suggestions_arrow_left);
		arrowRight = root.findViewById(R.id.suggestions_arrow_right);
		wordList = root.findViewById(R.id.suggestions_bar);
		defaultLeftText = arrowLeft != null ? arrowLeft.getText() : null;
		defaultRightText = arrowRight != null ? arrowRight.getText() : null;
		if (arrowLeft != null) arrowLeft.setTypeface(Typeface.DEFAULT_BOLD);
		if (arrowRight != null) arrowRight.setTypeface(Typeface.DEFAULT_BOLD);

		if (view != null) {
			view.setLayoutManager(new LinearLayoutManager(view.getContext(), RecyclerView.HORIZONTAL, false));
			view.setAdapter(adapter);
			view.setItemAnimator(null);
			view.setVisibility(View.GONE); // the container is not resized here, because it has not been sized yet
		}
	}


	/**
	 * The height of the Pinyin row. The keyboard container has a fixed height (see
	 * BaseMainLayout.setKeyboardHeight()), that does not account for this row. Without making room
	 * for it, the row pushes the soft keys below the container edge and they get cut off.
	 */
	public static int getRowHeight(@NonNull View bar) {
		final float density = bar.getResources().getDisplayMetrics().density;
		final Paint paint = new Paint();
		paint.setTextSize(bar.getResources().getDimension(R.dimen.status_bar_text_size));
		final Paint.FontMetrics metrics = paint.getFontMetrics();
		// the text line + the 3dp top and bottom padding of pinyin_list_item.xml + a little safety margin
		return Math.round(metrics.bottom - metrics.top + 6 * density + 2 * density);
	}


	/**
	 * Shows or hides the row and grows or shrinks the fixed-height keyboard container accordingly.
	 */
	private void setRowVisible(boolean visible) {
		if (view == null) {
			return;
		}

		final boolean wasVisible = view.getVisibility() == View.VISIBLE;
		view.setVisibility(visible ? View.VISIBLE : View.GONE);

		if (wasVisible == visible || !(view.getParent() instanceof View)) {
			return;
		}

		final View container = (View) view.getParent();
		final ViewGroup.LayoutParams params = container.getLayoutParams();
		if (params != null && params.height > 0) {
			final int rowHeight = getRowHeight(view);
			params.height = Math.max(0, params.height + (visible ? rowHeight : -rowHeight));
			container.setLayoutParams(params);
		}
	}


	public boolean isAvailable() {
		return view != null;
	}


	/**
	 * The arrows take their own space, so the words are always fully visible between them.
	 */
	private void showArrows(boolean visible) {
		arrowsVisible = visible;
		updateArrowTexts();
		updateWordListPadding();

		for (TextView arrow : new TextView[] { arrowLeft, arrowRight }) {
			if (arrow != null) {
				styleArrow(arrow, arrow == arrowLeft, false);
				arrow.setVisibility(visible ? View.VISIBLE : View.GONE);
			}
		}
	}


	/**
	 * Customized build: draws the page indicator as an arrow-shaped label with the number inside, for example
	 * a white pentagon pointing left with a black "01". When the pages are unknown, the plain triangles are used.
	 *
	 * @param inverted true for the short "pressed" flash: dark shape with a light number.
	 */
	private void styleArrow(@NonNull TextView arrow, boolean left, boolean inverted) {
		final int light = settings.getKeyboardTextColor();
		final int dark = settings.getKeyboardBackground();

		if (pageCurrent > 0 && pageTotal > 0) {
			arrow.setBackground(new PageArrowDrawable(left, inverted ? dark : light, arrow.getResources().getDisplayMetrics().density));
			arrow.setTextColor(inverted ? light : dark);
		} else {
			arrow.setBackgroundColor(inverted ? light : dark);
			arrow.setTextColor(inverted ? dark : light);
		}
	}


	/**
	 * The pentagon: a rectangle with one pointed side. The point looks outwards, so the left label points left and the right one points right.
	 */
	private static class PageArrowDrawable extends Drawable {
		private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
		private final Path path = new Path();
		private final boolean left;
		private final float density;

		PageArrowDrawable(boolean left, int fillColor, float density) {
			this.left = left;
			this.density = density;
			fill.setStyle(Paint.Style.FILL);
			fill.setColor(fillColor);
		}

		static int tipWidth(float density) {
			return Math.round(7 * density);
		}

		@Override
		public void draw(@NonNull Canvas canvas) {
			final float inset = 2 * density;
			final float l = getBounds().left + inset;
			final float r = getBounds().right - inset;
			final float t = getBounds().top + inset;
			final float b = getBounds().bottom - inset;
			final float mid = (t + b) / 2;
			final float tip = Math.min(tipWidth(density) + inset, (r - l) / 2);

			path.reset();
			if (left) {
				path.moveTo(l, mid);
				path.lineTo(l + tip, t);
				path.lineTo(r, t);
				path.lineTo(r, b);
				path.lineTo(l + tip, b);
			} else {
				path.moveTo(r, mid);
				path.lineTo(r - tip, b);
				path.lineTo(l, b);
				path.lineTo(l, t);
				path.lineTo(r - tip, t);
			}
			path.close();
			canvas.drawPath(path, fill);
		}

		@Override public void setAlpha(int alpha) { fill.setAlpha(alpha); }
		@Override public void setColorFilter(@Nullable ColorFilter colorFilter) { fill.setColorFilter(colorFilter); }
		@Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
	}


	/**
	 * Customized build: the arrows show the pages as arrow-shaped labels: "01" on the left and "02" on the right on the first page, "02" and "03" on the second one.
	 * The right one wraps to "01" on the last page, because that is where the next step goes.
	 *
	 * @param current the number of the current page, starting from 1. 0 or less shows the plain triangles.
	 * @param total   how many pages there are
	 */
	public void setPages(int current, int total) {
		if (current == pageCurrent && total == pageTotal) {
			return;
		}

		pageCurrent = current;
		pageTotal = total;
		updateArrowTexts();
		updateWordListPadding();
		if (arrowsVisible) {
			if (arrowLeft != null) styleArrow(arrowLeft, true, false);
			if (arrowRight != null) styleArrow(arrowRight, false, false);
		}
	}


	private void updateArrowTexts() {
		if (pageCurrent > 0 && pageTotal > 0) {
			final int next = pageCurrent + 1 > pageTotal ? 1 : pageCurrent + 1;
			if (arrowLeft != null) arrowLeft.setText(String.format(java.util.Locale.US, "%02d", pageCurrent));
			if (arrowRight != null) arrowRight.setText(String.format(java.util.Locale.US, "%02d", next));
		} else {
			if (arrowLeft != null && defaultLeftText != null) arrowLeft.setText(defaultLeftText);
			if (arrowRight != null && defaultRightText != null) arrowRight.setText(defaultRightText);
		}
	}


	/**
	 * The arrows take their own space, wide enough for the page numbers, so the words are always fully visible between them.
	 */
	private void updateWordListPadding() {
		if (wordList == null) {
			return;
		}

		final float density = wordList.getResources().getDisplayMetrics().density;
		int side = 0;

		if (arrowsVisible) {
			float widest = 0;
			for (TextView arrow : new TextView[] { arrowLeft, arrowRight }) {
				if (arrow != null) {
					widest = Math.max(widest, arrow.getPaint().measureText(arrow.getText().toString()));
				}
			}

			side = Math.max(Math.round(28 * density), Math.round(widest + 8 * density));
		}

		final boolean shaped = pageCurrent > 0 && pageTotal > 0;
		final int tip = shaped ? PageArrowDrawable.tipWidth(density) : 0;
		final int small = Math.round(2 * density);
		if (shaped) {
			side += tip;
		}

		for (TextView arrow : new TextView[] { arrowLeft, arrowRight }) {
			if (arrow != null && side > 0) {
				arrow.setMinWidth(side);
				// keep the number in the flat part of the shape, away from the point
				if (arrow == arrowLeft) {
					arrow.setPadding(small + tip, 0, small, 0);
				} else {
					arrow.setPadding(small, 0, small + tip, 0);
				}
			}
		}

		wordList.setClipToPadding(true);
		wordList.setPadding(side, wordList.getPaddingTop(), side, wordList.getPaddingBottom());
	}


	@SuppressLint("NotifyDataSetChanged")
	public void set(@Nullable List<String> rows, int newSelected) {
		if (view == null) {
			return;
		}

		items.clear();

		if (rows == null || rows.isEmpty()) {
			selected = -1;
			adapter.notifyDataSetChanged();
			setRowVisible(false);
			showArrows(false);
			return;
		}

		items.addAll(rows);
		selected = newSelected;
		adapter.notifyDataSetChanged();
		setRowVisible(true);
		showArrows(true);

		if (selected >= 0 && selected < items.size()) {
			view.scrollToPosition(selected);
		}
	}


	/**
	 * Lights up the arrow of the direction we have just scrolled to: the colors of the shape and the number are swapped for a moment.
	 */
	public void flashArrow(boolean left) {
		final TextView arrow = left ? arrowLeft : arrowRight;
		if (arrow == null || !arrowsVisible) {
			return;
		}

		styleArrow(arrow, left, true);
		arrow.postDelayed(() -> styleArrow(arrow, left, false), 180);
	}


	private static class SoundHolder extends RecyclerView.ViewHolder {
		final TextView text;

		SoundHolder(@NonNull View itemView) {
			super(itemView);
			text = (TextView) itemView;
		}
	}


	private class SoundsAdapter extends RecyclerView.Adapter<SoundHolder> {
		@NonNull
		@Override
		public SoundHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
			return new SoundHolder(LayoutInflater.from(parent.getContext()).inflate(R.layout.pinyin_list_item, parent, false));
		}

		@Override
		public void onBindViewHolder(@NonNull SoundHolder holder, int position) {
			final boolean isSelected = position == selected;
			holder.text.setText(items.get(position));
			holder.text.setTextColor(isSelected ? settings.getSuggestionSelectedColor() : settings.getKeyboardTextColor());
			holder.text.setBackgroundColor(isSelected ? settings.getSuggestionSelectedBackground() : Color.TRANSPARENT);
		}

		@Override
		public int getItemCount() {
			return items.size();
		}
	}
}
