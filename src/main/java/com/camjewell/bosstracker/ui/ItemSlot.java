package com.camjewell.bosstracker.ui;

import java.awt.BasicStroke;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.geom.RoundRectangle2D;
import javax.swing.JLabel;
import javax.swing.JPanel;

/**
 * One item in a loot grid: a dark rounded inset, outlined brighter while the mouse is over it, or
 * in its value tier's colour when it has one.
 */
class ItemSlot extends JPanel
{
	private boolean hovered;
	private Color tierColor;

	ItemSlot(JLabel itemLabel)
	{
		super(new BorderLayout());
		setOpaque(false);
		setPreferredSize(new Dimension(40, 40));
		add(itemLabel, BorderLayout.CENTER);
		itemLabel.addMouseListener(new MouseAdapter()
		{
			@Override
			public void mouseEntered(MouseEvent e)
			{
				hovered = true;
				repaint();
			}

			@Override
			public void mouseExited(MouseEvent e)
			{
				hovered = false;
				repaint();
			}
		});
	}

	/** Outlines the slot in {@code color}, a little heavier than the plain outline; null for none. */
	void setTierColor(Color color)
	{
		tierColor = color;
		repaint();
	}

	@Override
	protected void paintComponent(Graphics g)
	{
		Graphics2D g2 = (Graphics2D) g.create();
		try
		{
			g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
			g2.setColor(PanelStyle.SLOT);
			g2.fillRoundRect(0, 0, getWidth(), getHeight(), PanelStyle.SMALL_ARC, PanelStyle.SMALL_ARC);
			if (tierColor != null)
			{
				g2.setColor(hovered ? tierColor.brighter() : tierColor);
				g2.setStroke(new BasicStroke(1.5f));
				g2.draw(new RoundRectangle2D.Float(0.75f, 0.75f, getWidth() - 1.5f, getHeight() - 1.5f,
					PanelStyle.SMALL_ARC, PanelStyle.SMALL_ARC));
			}
			else
			{
				g2.setColor(hovered ? PanelStyle.SLOT_HOVER_BORDER : PanelStyle.SLOT_BORDER);
				g2.drawRoundRect(0, 0, getWidth() - 1, getHeight() - 1, PanelStyle.SMALL_ARC, PanelStyle.SMALL_ARC);
			}
		}
		finally
		{
			g2.dispose();
		}
	}
}
