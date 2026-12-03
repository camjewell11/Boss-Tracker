package com.camjewell.bosstracker.ui;

import java.awt.BorderLayout;
import java.awt.Dimension;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import javax.swing.JLabel;
import javax.swing.JPanel;

/** One item in a loot grid: a dark rounded inset, outlined brighter while the mouse is over it. */
class ItemSlot extends JPanel
{
	private boolean hovered;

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

	@Override
	protected void paintComponent(Graphics g)
	{
		Graphics2D g2 = (Graphics2D) g.create();
		try
		{
			g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
			g2.setColor(PanelStyle.SLOT);
			g2.fillRoundRect(0, 0, getWidth(), getHeight(), PanelStyle.SMALL_ARC, PanelStyle.SMALL_ARC);
			g2.setColor(hovered ? PanelStyle.SLOT_HOVER_BORDER : PanelStyle.SLOT_BORDER);
			g2.drawRoundRect(0, 0, getWidth() - 1, getHeight() - 1, PanelStyle.SMALL_ARC, PanelStyle.SMALL_ARC);
		}
		finally
		{
			g2.dispose();
		}
	}
}
