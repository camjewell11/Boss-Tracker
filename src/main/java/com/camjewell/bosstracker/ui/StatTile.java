package com.camjewell.bosstracker.ui;

import java.awt.BorderLayout;
import java.awt.Dimension;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.GridLayout;
import java.awt.RenderingHints;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.SwingConstants;
import javax.swing.border.EmptyBorder;
import net.runelite.client.ui.FontManager;

/**
 * A headline number in a small rounded tile: its name in small muted capitals above the value.
 * Laid out in rows of two or three, such as GP/Hr, GP/Kill and Total GP.
 */
class StatTile extends JPanel
{
	private final JLabel keyLabel = new JLabel("", SwingConstants.CENTER);
	private final JLabel valueLabel = new JLabel("", SwingConstants.CENTER);

	StatTile(String key, String value)
	{
		super(new BorderLayout(0, 1));
		setOpaque(false);
		setInheritsPopupMenu(true);
		setBorder(new EmptyBorder(4, 3, 4, 3));
		keyLabel.setFont(FontManager.getRunescapeSmallFont());
		keyLabel.setForeground(PanelStyle.MUTED);
		valueLabel.setFont(FontManager.getRunescapeBoldFont());
		valueLabel.setForeground(PanelStyle.TEXT);
		keyLabel.setInheritsPopupMenu(true);
		valueLabel.setInheritsPopupMenu(true);
		add(keyLabel, BorderLayout.NORTH);
		add(valueLabel, BorderLayout.CENTER);
		set(key, value);
	}

	void set(String key, String value)
	{
		String name = key.toUpperCase();
		if (!name.equals(keyLabel.getText()))
		{
			keyLabel.setText(name);
		}
		if (!value.equals(valueLabel.getText()))
		{
			valueLabel.setText(value);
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
	protected void paintComponent(Graphics g)
	{
		Graphics2D g2 = (Graphics2D) g.create();
		try
		{
			g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
			g2.setColor(PanelStyle.TILE);
			g2.fillRoundRect(0, 0, getWidth(), getHeight(), PanelStyle.SMALL_ARC, PanelStyle.SMALL_ARC);
		}
		finally
		{
			g2.dispose();
		}
	}

	/** Tiles side by side, sharing the width equally. */
	static JPanel row(StatTile... tiles)
	{
		JPanel row = new JPanel(new GridLayout(1, tiles.length, 4, 0))
		{
			@Override
			public Dimension getMaximumSize()
			{
				return new Dimension(Integer.MAX_VALUE, getPreferredSize().height);
			}
		};
		row.setOpaque(false);
		row.setInheritsPopupMenu(true);
		for (StatTile tile : tiles)
		{
			row.add(tile);
		}
		return row;
	}
}
