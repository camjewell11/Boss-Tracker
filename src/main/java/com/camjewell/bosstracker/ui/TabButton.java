package com.camjewell.bosstracker.ui;

import java.awt.Dimension;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import javax.swing.Icon;
import javax.swing.JToggleButton;
import net.runelite.client.ui.FontManager;

/**
 * A flat tab: muted text, turning white with a teal underline while it's the view shown. The
 * underline can be held off while another view (the search) covers the tab's own. Drawn here in
 * full, as the look and feel would otherwise recolour a selected toggle's text its own way.
 */
class TabButton extends JToggleButton
{
	private static final int UNDERLINE = 2;
	private static final int HEIGHT = 26;

	private boolean covered;

	TabButton(String text)
	{
		super(text);
		init();
	}

	TabButton(Icon icon)
	{
		super(icon);
		init();
	}

	private void init()
	{
		setFont(FontManager.getRunescapeBoldFont());
		setContentAreaFilled(false);
		setBorderPainted(false);
		setFocusPainted(false);
		setRolloverEnabled(true);
		setOpaque(false);
	}

	/** Whether another view is showing over this tab's, so it shouldn't look selected. */
	void setCovered(boolean covered)
	{
		this.covered = covered;
		repaint();
	}

	@Override
	public Dimension getPreferredSize()
	{
		int width = getIcon() != null ? getIcon().getIconWidth() + 12
			: getFontMetrics(getFont()).stringWidth(getText()) + 16;
		return new Dimension(width, HEIGHT);
	}

	@Override
	protected void paintComponent(Graphics g)
	{
		Graphics2D g2 = (Graphics2D) g.create();
		try
		{
			boolean shown = isSelected() && !covered;
			boolean hover = getModel().isRollover();
			if (hover && !shown)
			{
				g2.setColor(PanelStyle.ROW_HOVER);
				g2.fillRect(0, 0, getWidth(), getHeight() - UNDERLINE);
			}

			Icon icon = getIcon();
			if (icon != null)
			{
				icon.paintIcon(this, g2, (getWidth() - icon.getIconWidth()) / 2,
					(getHeight() - UNDERLINE - icon.getIconHeight()) / 2);
			}
			else
			{
				g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_OFF);
				g2.setFont(getFont());
				g2.setColor(shown || hover ? PanelStyle.TEXT : PanelStyle.MUTED);
				FontMetrics metrics = g2.getFontMetrics();
				int x = (getWidth() - metrics.stringWidth(getText())) / 2;
				int y = (getHeight() - UNDERLINE - metrics.getHeight()) / 2 + metrics.getAscent();
				g2.drawString(getText(), x, y);
			}

			g2.setColor(shown ? PanelStyle.ACCENT : PanelStyle.RULE);
			int lineHeight = shown ? UNDERLINE : 1;
			g2.fillRect(0, getHeight() - lineHeight, getWidth(), lineHeight);
		}
		finally
		{
			g2.dispose();
		}
	}
}
