package com.camjewell.bosstracker.ui;

import java.awt.Color;
import java.awt.Component;
import java.awt.Container;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.Insets;
import java.awt.LayoutManager;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.SwingConstants;

/**
 * One stat: a muted name on the left and its white value lined up on the right. When both don't
 * fit on one line, as with a long item name, the value drops to its own line beneath, still on the
 * right. Hover text and right-click menus apply to the whole row.
 */
class StatRow extends JPanel
{
	private static final int GAP = 8;

	private final JLabel keyLabel = new JLabel();
	private final JLabel valueLabel = new JLabel();
	private int laidOutWidth;

	StatRow(String key, String value)
	{
		setLayout(new RowLayout());
		setOpaque(false);
		setInheritsPopupMenu(true);
		keyLabel.setForeground(PanelStyle.MUTED);
		valueLabel.setForeground(PanelStyle.TEXT);
		valueLabel.setHorizontalAlignment(SwingConstants.RIGHT);
		keyLabel.setInheritsPopupMenu(true);
		valueLabel.setInheritsPopupMenu(true);
		add(keyLabel);
		add(valueLabel);
		set(key, value);
	}

	/** Takes names written as "Kills: " as well, dropping the colon. */
	void set(String key, String value)
	{
		String name = key.trim();
		if (name.endsWith(":"))
		{
			name = name.substring(0, name.length() - 1);
		}
		setText(keyLabel, name);
		setText(valueLabel, value);
	}

	void setValue(String value)
	{
		setText(valueLabel, value);
	}

	void setValueColor(Color color)
	{
		valueLabel.setForeground(color);
	}

	void setKeyColor(Color color)
	{
		keyLabel.setForeground(color);
	}

	void setStatFont(Font font)
	{
		keyLabel.setFont(font);
		valueLabel.setFont(font);
	}

	/** Changing a label's text re-lays the panel out, so it's only set when it changes. */
	private static void setText(JLabel label, String text)
	{
		if (!text.equals(label.getText()))
		{
			label.setText(text);
		}
	}

	@Override
	public void setToolTipText(String text)
	{
		super.setToolTipText(text);
		keyLabel.setToolTipText(text);
		valueLabel.setToolTipText(text);
	}

	@Override
	public Dimension getMaximumSize()
	{
		return new Dimension(Integer.MAX_VALUE, getPreferredSize().height);
	}

	/**
	 * Whether this row needs two lines is only known once it's given a width, so a change of
	 * width that flips it asks for another layout pass with the right height.
	 */
	@Override
	public void setBounds(int x, int y, int width, int height)
	{
		boolean wasStacked = stacked(laidOutWidth);
		super.setBounds(x, y, width, height);
		if (width != laidOutWidth)
		{
			laidOutWidth = width;
			if (stacked(width) != wasStacked)
			{
				revalidate();
			}
		}
	}

	private boolean stacked(int width)
	{
		if (width <= 0)
		{
			return false;
		}
		Insets insets = getInsets();
		int available = width - insets.left - insets.right;
		return keyLabel.getPreferredSize().width + GAP + valueLabel.getPreferredSize().width > available;
	}

	private final class RowLayout implements LayoutManager
	{
		@Override
		public void addLayoutComponent(String name, Component comp)
		{
		}

		@Override
		public void removeLayoutComponent(Component comp)
		{
		}

		@Override
		public Dimension preferredLayoutSize(Container parent)
		{
			Dimension key = keyLabel.getPreferredSize();
			Dimension value = valueLabel.getPreferredSize();
			Insets insets = getInsets();
			int height = stacked(laidOutWidth) ? key.height + value.height : Math.max(key.height, value.height);
			return new Dimension(key.width + GAP + value.width + insets.left + insets.right,
				height + insets.top + insets.bottom);
		}

		@Override
		public Dimension minimumLayoutSize(Container parent)
		{
			Dimension preferred = preferredLayoutSize(parent);
			return new Dimension(0, preferred.height);
		}

		@Override
		public void layoutContainer(Container parent)
		{
			Insets insets = getInsets();
			int x = insets.left;
			int y = insets.top;
			int width = getWidth() - insets.left - insets.right;
			Dimension key = keyLabel.getPreferredSize();
			Dimension value = valueLabel.getPreferredSize();
			if (stacked(getWidth()))
			{
				keyLabel.setBounds(x, y, Math.min(key.width, width), key.height);
				valueLabel.setBounds(x, y + key.height, width, value.height);
			}
			else
			{
				int rowHeight = Math.max(key.height, value.height);
				keyLabel.setBounds(x, y + (rowHeight - key.height) / 2, key.width, key.height);
				int valueWidth = Math.min(value.width, width - key.width - GAP);
				valueLabel.setBounds(x + width - valueWidth, y + (rowHeight - value.height) / 2, valueWidth, value.height);
			}
		}
	}
}
