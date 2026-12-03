package com.camjewell.bosstracker.ui;

import java.awt.Color;
import java.awt.Dimension;
import java.awt.GradientPaint;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Insets;
import java.awt.LayoutManager;
import java.awt.RenderingHints;
import java.awt.Shape;
import java.awt.geom.RoundRectangle2D;
import javax.swing.JPanel;
import javax.swing.border.EmptyBorder;

/**
 * A rounded, outlined panel: one History row, one search result, the session or goal block. It
 * leaves {@code gapBelow} pixels unpainted under itself, so cards stacked in a list are spaced
 * without separate spacers. An optional accent paints a stripe down its left edge, fading from one
 * colour to another when given two.
 */
class Card extends JPanel
{
	private static final int ACCENT_WIDTH = 3;

	private final int gapBelow;
	private Color accent;
	private Color accentTo;
	private Color fill = PanelStyle.CARD;

	Card(LayoutManager layout, Insets padding, int gapBelow)
	{
		super(layout);
		this.gapBelow = gapBelow;
		setOpaque(false);
		setBorder(new EmptyBorder(padding.top, padding.left, padding.bottom + gapBelow, padding.right));
	}

	/** A stripe down the left edge, or none for null. {@code to} fades it into a second colour. */
	void setAccent(Color from, Color to)
	{
		accent = from;
		accentTo = to;
		repaint();
	}

	void setFill(Color fill)
	{
		this.fill = fill;
		repaint();
	}

	@Override
	public Dimension getMaximumSize()
	{
		return new Dimension(Integer.MAX_VALUE, getPreferredSize().height);
	}

	@Override
	protected void paintComponent(Graphics g)
	{
		int width = getWidth();
		int height = getHeight() - gapBelow;
		if (width <= 0 || height <= 0)
		{
			return;
		}
		Graphics2D g2 = (Graphics2D) g.create();
		try
		{
			g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
			Shape shape = new RoundRectangle2D.Float(0, 0, width, height, PanelStyle.ARC, PanelStyle.ARC);
			g2.setColor(fill);
			g2.fill(shape);

			if (accent != null)
			{
				Graphics2D stripe = (Graphics2D) g2.create();
				stripe.clip(shape);
				stripe.setPaint(accentTo != null ? new GradientPaint(0, 0, accent, 0, height, accentTo) : accent);
				stripe.fillRect(0, 0, ACCENT_WIDTH, height);
				stripe.dispose();
			}

			g2.setColor(PanelStyle.CARD_BORDER);
			g2.draw(new RoundRectangle2D.Float(0.5f, 0.5f, width - 1, height - 1, PanelStyle.ARC, PanelStyle.ARC));
		}
		finally
		{
			g2.dispose();
		}
	}
}
