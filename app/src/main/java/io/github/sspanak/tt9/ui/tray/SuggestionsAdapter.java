package io.github.sspanak.tt9.ui.tray;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Color;
import android.text.SpannableString;
import android.text.style.RelativeSizeSpan;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import java.util.List;
import java.util.function.Consumer;

public class SuggestionsAdapter extends RecyclerView.Adapter<SuggestionsAdapter.ViewHolder> {
	private final Consumer<Integer> onItemClick;
	private final Consumer<Integer> onItemLongClick;
	private final int layout;
	private final int textViewResourceId;
	private final LayoutInflater mInflater;
	private final List<String> mSuggestions;
	private float textSize;

	private int colorDefault;
	private int colorHighlight;
	private int backgroundHighlight;
	private int selectedIndex = 0;
	private boolean selectionVisible = true;

	// Customized build: the adapter can show only a "page" of the list: the items from windowStart to windowEnd
	// (exclusive). windowEnd < 0 means the whole list. The positions given to the click handlers and to
	// setSelection() are always indexes of the whole list, not positions inside the page.
	private int windowStart = 0;
	private int windowEnd = -1;


	public SuggestionsAdapter(Context context, @NonNull Consumer<Integer> onItemClick, @NonNull Consumer<Integer> onItemLongClick, int layout, int textViewResourceId, List<String> suggestions) {
		this.onItemClick = onItemClick;
		this.onItemLongClick = onItemLongClick;
		this.layout = layout;
		this.textViewResourceId = textViewResourceId;
		this.mInflater = LayoutInflater.from(context);
		this.mSuggestions = suggestions;
	}


	@NonNull
	@Override
	public ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
		return new ViewHolder(mInflater.inflate(layout, parent, false));
	}


	@Override
	public void onBindViewHolder(ViewHolder holder, int position) {
		final int index = position + windowStart;
		if (index < 0 || index >= mSuggestions.size()) {
			holder.suggestionItem.setText("");
			holder.suggestionItem.setTag(-1);
			return;
		}

		SpannableString scaledText = new SpannableString(mSuggestions.get(index));
		scaledText.setSpan(new RelativeSizeSpan(textSize), 0, scaledText.length(), 0);
		holder.suggestionItem.setText(scaledText);

		holder.suggestionItem.setTag(index);
		final boolean isSelected = selectionVisible && selectedIndex == index;
		holder.suggestionItem.setTextColor(isSelected ? colorHighlight : colorDefault);
		holder.suggestionItem.setBackgroundColor(isSelected ? backgroundHighlight : Color.TRANSPARENT);
		holder.suggestionItem.setOnClickListener(v -> {
			final int tag = (int) v.getTag();
			if (tag >= 0) onItemClick.accept(tag);
		});
		holder.suggestionItem.setOnLongClickListener(v -> {
			final int tag = (int) v.getTag();
			if (tag >= 0) onItemLongClick.accept(tag);
			return true;
		});
	}


	@Override
	public int getItemCount() {
		final int end = windowEnd < 0 ? mSuggestions.size() : Math.min(windowEnd, mSuggestions.size());
		return Math.max(0, end - windowStart);
	}


	/**
	 * Customized build: shows only the items from "start" to "end" (exclusive). An "end" below zero shows everything
	 * from "start" on.
	 */
	@SuppressLint("NotifyDataSetChanged")
	public void setWindow(int start, int end) {
		windowStart = Math.max(0, start);
		windowEnd = end;
		notifyDataSetChanged();
	}


	/**
	 * Customized build: hides the highlight of the selected word, while the Pinyin sounds are being selected.
	 */
	@SuppressLint("NotifyDataSetChanged")
	public void setSelectionVisible(boolean visible) {
		if (selectionVisible != visible) {
			selectionVisible = visible;
			notifyDataSetChanged();
		}
	}


	public void setSelection(int newIndex) {
		notifyIfShown(selectedIndex);
		selectedIndex = newIndex;
		notifyIfShown(selectedIndex);
	}


	private void notifyIfShown(int index) {
		final int position = index - windowStart;
		if (position >= 0 && position < getItemCount()) {
			notifyItemChanged(position);
		}
	}


	@SuppressLint("NotifyDataSetChanged")
	public void resetItems(int newIndex) {
		selectedIndex = newIndex;
		notifyDataSetChanged();
	}


	public void setTextSize(float size) {
		textSize = size;
	}


	public void setColorDefault(int colorDefault) {
		this.colorDefault = colorDefault;
	}


	public void setColorHighlight(int colorHighlight) {
		this.colorHighlight = colorHighlight;
	}


	public void setBackgroundHighlight(int backgroundHighlight) {
		this.backgroundHighlight = backgroundHighlight;
	}


	public class ViewHolder extends RecyclerView.ViewHolder {
		final TextView suggestionItem;

		ViewHolder(View itemView) {
			super(itemView);
			suggestionItem = itemView.findViewById(textViewResourceId);
		}
	}
}
