package com.camjewell.bosstracker.ui;

import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Container;
import java.awt.Dimension;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Insets;
import java.awt.LayoutManager;
import java.awt.RenderingHints;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import javax.swing.AbstractButton;
import javax.swing.Icon;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JToggleButton;
import javax.swing.SwingConstants;
import javax.swing.border.EmptyBorder;
import net.runelite.client.ui.ColorScheme;
import net.runelite.client.ui.FontManager;

/**
 * The side panel's colours, spacing and shared pieces, so every section is drawn the same way:
 * rounded cards on the panel background, small uppercase section headings with a rule after them,
 * muted labels beside white values, and inset item slots.
 */
final class PanelStyle
{
	private PanelStyle()
	{
	}

	/** The panel behind everything. */
	static final Color BACKGROUND = ColorScheme.DARK_GRAY_COLOR;
	/** A card's fill: History rows, search results, the session and goal cards. */
	static final Color CARD = ColorScheme.DARKER_GRAY_COLOR;
	static final Color CARD_BORDER = new Color(52, 52, 52);
	/** Stat tiles: a step lighter than the panel so they read as a group. */
	static final Color TILE = new Color(47, 47, 47);
	static final Color RULE = new Color(60, 60, 60);
	/** Item slots sit darker than anything around them, like an inventory. */
	static final Color SLOT = new Color(24, 24, 24);
	static final Color SLOT_BORDER = new Color(46, 46, 46);
	static final Color SLOT_HOVER_BORDER = new Color(110, 110, 110);

	static final Color BUTTON = new Color(55, 55, 55);
	static final Color BUTTON_HOVER = new Color(66, 66, 66);
	static final Color BUTTON_SELECTED = new Color(80, 80, 80);
	/** Hover wash for rows that are themselves buttons, such as a History row's name. */
	static final Color ROW_HOVER = new Color(255, 255, 255, 14);

	/** The plugin's teal: the selected tab, the goal bar's highlights. */
	static final Color ACCENT = new Color(56, 164, 184);
	static final Color TEXT = Color.WHITE;
	static final Color MUTED = ColorScheme.LIGHT_GRAY_COLOR;
	/** Low-emphasis controls, such as a row's delete cross until it's hovered. */
	static final Color SUBTLE = new Color(118, 118, 118);
	static final Color DANGER = new Color(230, 92, 80);

	static final Color ACTIVE = new Color(71, 226, 12);
	static final Color PAUSED = new Color(227, 160, 27);
	static final Color ENDED = new Color(187, 187, 187);

	static final int ARC = 10;
	static final int SMALL_ARC = 6;
	/** Space between stacked cards. */
	static final int CARD_GAP = 6;
	/** Space between a session tab section and the next. */
	static final int SECTION_GAP = 10;

	static String hex(Color color)
	{
		return String.format("#%02x%02x%02x", color.getRed(), color.getGreen(), color.getBlue());
	}

	/**
	 * A small uppercase heading with a thin rule running to the right edge, and an optional
	 * control (a toggle, a count) after the rule.
	 */
	static JPanel sectionHeader(String title, JComponent east)
	{
		return sectionHeader(headingLabel(title), east);
	}

	static JPanel sectionHeader(JComponent west, JComponent east)
	{
		JPanel header = new FullWidthPanel(new BorderLayout(6, 0));
		header.setOpaque(false);
		header.setBorder(new EmptyBorder(0, 0, 4, 0));
		header.add(west, BorderLayout.WEST);
		header.add(new Rule(), BorderLayout.CENTER);
		if (east != null)
		{
			header.add(east, BorderLayout.EAST);
		}
		return header;
	}

	static JLabel headingLabel(String title)
	{
		JLabel label = new JLabel(title.toUpperCase());
		label.setFont(FontManager.getRunescapeSmallFont());
		label.setForeground(MUTED);
		return label;
	}

	/** A thin horizontal line through the middle of whatever height it's given. */
	static final class Rule extends JComponent
	{
		Rule()
		{
			setPreferredSize(new Dimension(0, 1));
		}

		@Override
		protected void paintComponent(Graphics g)
		{
			g.setColor(RULE);
			g.fillRect(0, getHeight() / 2, getWidth(), 1);
		}
	}

	/** A full-width line between two parts of a card or section, with space either side. */
	static JPanel divider()
	{
		JPanel divider = new FullWidthPanel(new BorderLayout());
		divider.setOpaque(false);
		divider.setBorder(new EmptyBorder(6, 0, 6, 0));
		Rule rule = new Rule();
		rule.setPreferredSize(new Dimension(0, 1));
		divider.add(rule, BorderLayout.CENTER);
		return divider;
	}

	/**
	 * A panel that never grows taller than it needs: in a vertical BoxLayout, panels otherwise
	 * stretch to share out any leftover height.
	 */
	static class FullWidthPanel extends JPanel
	{
		FullWidthPanel(java.awt.LayoutManager layout)
		{
			super(layout);
		}

		@Override
		public Dimension getMaximumSize()
		{
			return new Dimension(Integer.MAX_VALUE, getPreferredSize().height);
		}
	}

	/**
	 * Flat, rounded buttons a step lighter than the panel. {@code selectedForeground} is restated,
	 * or a toggle reverts to white text the moment it's selected, dropping any per-row colour.
	 */
	static void styleButton(AbstractButton button, Color foreground)
	{
		button.setBackground(BUTTON);
		button.setForeground(foreground);
		button.setFocusPainted(false);
		button.putClientProperty("FlatLaf.style",
			"borderColor: " + hex(BUTTON) + "; focusedBorderColor: " + hex(BUTTON) + "; hoverBorderColor: " + hex(BUTTON_HOVER) + "; "
				+ "hoverBackground: " + hex(BUTTON_HOVER) + "; pressedBackground: " + hex(BUTTON_SELECTED) + "; "
				+ "selectedBackground: " + hex(BUTTON_SELECTED) + "; selectedForeground: " + hex(foreground) + "; "
				+ "arc: " + SMALL_ARC + "; focusWidth: 0; innerFocusWidth: 0;");
	}

	/**
	 * A toggle that is a card's own title line, such as a History row's boss name: no fill of its
	 * own, so the card shows through, and a faint wash while hovered. Text stays in
	 * {@code foreground} whether or not it's toggled on.
	 */
	static JToggleButton rowButton(String text, Color foreground)
	{
		JToggleButton button = new JToggleButton(text)
		{
			@Override
			protected void paintComponent(Graphics g)
			{
				if (getModel().isRollover())
				{
					g.setColor(ROW_HOVER);
					g.fillRect(0, 0, getWidth(), getHeight());
				}
				super.paintComponent(g);
			}
		};
		styleButton(button, foreground);
		button.setContentAreaFilled(false);
		button.setBorderPainted(false);
		button.setRolloverEnabled(true);
		button.setOpaque(false);
		button.setHorizontalAlignment(SwingConstants.LEFT);
		button.setBorder(new EmptyBorder(5, 6, 3, 6));
		return button;
	}

	/**
	 * Makes a low-emphasis button (a row's delete cross) brighten to {@code hover} only while the
	 * mouse is over it.
	 */
	static void hoverForeground(AbstractButton button, Color idle, Color hover)
	{
		button.setForeground(idle);
		button.addMouseListener(new MouseAdapter()
		{
			@Override
			public void mouseEntered(MouseEvent e)
			{
				button.setForeground(hover);
			}

			@Override
			public void mouseExited(MouseEvent e)
			{
				button.setForeground(idle);
			}
		});
	}

	/**
	 * Lays its visible children out top to bottom at full width, each at its own height with
	 * {@code gap} between, unlike a one-column grid, which makes every row as tall as the tallest.
	 */
	static final class RowsLayout implements LayoutManager
	{
		private final int gap;

		RowsLayout(int gap)
		{
			this.gap = gap;
		}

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
			int width = 0;
			int height = 0;
			int shown = 0;
			for (Component child : parent.getComponents())
			{
				if (child.isVisible())
				{
					Dimension size = child.getPreferredSize();
					width = Math.max(width, size.width);
					height += size.height;
					shown++;
				}
			}
			Insets insets = parent.getInsets();
			return new Dimension(width + insets.left + insets.right,
				height + Math.max(0, shown - 1) * gap + insets.top + insets.bottom);
		}

		@Override
		public Dimension minimumLayoutSize(Container parent)
		{
			return preferredLayoutSize(parent);
		}

		@Override
		public void layoutContainer(Container parent)
		{
			Insets insets = parent.getInsets();
			int width = parent.getWidth() - insets.left - insets.right;
			int y = insets.top;
			for (Component child : parent.getComponents())
			{
				if (child.isVisible())
				{
					int height = child.getPreferredSize().height;
					child.setBounds(insets.left, y, width, height);
					y += height + gap;
				}
			}
		}
	}

	/** A filled circle, such as the session status dot. Drawn rather than typed: the game fonts lack "●". */
	static Icon dot(Color color, int size)
	{
		return new Icon()
		{
			@Override
			public void paintIcon(Component c, Graphics g, int x, int y)
			{
				Graphics2D g2 = (Graphics2D) g.create();
				g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
				g2.setColor(color);
				g2.fillOval(x, y, size, size);
				g2.dispose();
			}

			@Override
			public int getIconWidth()
			{
				return size;
			}

			@Override
			public int getIconHeight()
			{
				return size;
			}
		};
	}

	/** A small triangle pointing down (open) or right (collapsed), for collapsible headings. */
	static Icon chevron(boolean open, Color color)
	{
		return new Icon()
		{
			@Override
			public void paintIcon(Component c, Graphics g, int x, int y)
			{
				Graphics2D g2 = (Graphics2D) g.create();
				g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
				g2.setColor(color);
				if (open)
				{
					g2.fillPolygon(new int[]{x, x + 7, x + 3}, new int[]{y + 2, y + 2, y + 6}, 3);
				}
				else
				{
					g2.fillPolygon(new int[]{x + 2, x + 2, x + 6}, new int[]{y, y + 7, y + 3}, 3);
				}
				g2.dispose();
			}

			@Override
			public int getIconWidth()
			{
				return 8;
			}

			@Override
			public int getIconHeight()
			{
				return 8;
			}
		};
	}

	/**
	 * Lets right-clicks anywhere inside {@code container} open its menu: a child that takes mouse
	 * events for its tooltip would otherwise swallow them.
	 */
	static void inheritPopupMenu(Container container)
	{
		for (Component child : container.getComponents())
		{
			if (child instanceof JComponent)
			{
				JComponent component = (JComponent) child;
				if (component.getComponentPopupMenu() == null)
				{
					component.setInheritsPopupMenu(true);
				}
				inheritPopupMenu(component);
			}
		}
	}
}
