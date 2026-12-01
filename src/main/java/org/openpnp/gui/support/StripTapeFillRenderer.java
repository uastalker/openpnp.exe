package org.openpnp.gui.support;

import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.text.MessageFormat;

import javax.swing.BorderFactory;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JTable;
import javax.swing.SwingConstants;
import javax.swing.UIManager;
import javax.swing.border.Border;
import javax.swing.table.TableCellRenderer;

import org.openpnp.Translations;

/**
 * Progress bar for the feeders table. The filled length is the tape still left.
 * The color moves from green to red as that remainder runs out.
 */
public class StripTapeFillRenderer extends JPanel implements TableCellRenderer {
    private static final Border noFocusBorder = BorderFactory.createEmptyBorder(1, 1, 1, 1);
    private static final Color trackColor = new Color(214, 214, 214);
    private static final Color unlimitedColor = new Color(120, 120, 120);

    private final JLabel label = new JLabel();
    private StripTapeFill fill;
    private Color barColor;

    public StripTapeFillRenderer() {
        setLayout(new BorderLayout());
        setOpaque(true);
        label.setOpaque(false);
        label.setHorizontalAlignment(SwingConstants.CENTER);
        add(label, BorderLayout.CENTER);
    }

    @Override
    public Component getTableCellRendererComponent(JTable table, Object value, boolean isSelected,
            boolean hasFocus, int row, int column) {
        label.setFont(table.getFont());
        if (isSelected) {
            setBackground(table.getSelectionBackground());
        }
        else {
            Color alternate = UIManager.getColor("Table.alternateRowColor");
            if (alternate != null && (row % 2) != 0) {
                setBackground(alternate);
            }
            else {
                setBackground(table.getBackground());
            }
        }
        if (hasFocus) {
            setBorder(UIManager.getBorder("Table.focusCellHighlightBorder"));
        }
        else {
            setBorder(noFocusBorder);
        }
        if (value instanceof StripTapeFill) {
            fill = (StripTapeFill) value;
        }
        else {
            fill = StripTapeFill.notAStrip();
        }
        if (fill.isLimited()) {
            barColor = fill.getColor();
            label.setForeground(Color.BLACK);
            label.setText(fill.getRemaining() + " / " + fill.getMaxFeedCount());
            setToolTipText(MessageFormat.format(
                    Translations.getString("FeedersTableModel.TapeTooltip"),
                    Integer.valueOf(fill.getFeedCount()),
                    Integer.valueOf(fill.getMaxFeedCount()),
                    Integer.valueOf(fill.getRemaining())));
        }
        else if (fill.isStrip()) {
            barColor = null;
            label.setForeground(unlimitedColor);
            label.setText("\u2014");
            setToolTipText(Translations.getString("FeedersTableModel.TapeUnlimited"));
        }
        else {
            barColor = null;
            label.setText("");
            setToolTipText(null);
        }
        return this;
    }

    @Override
    protected void paintComponent(Graphics graphics) {
        super.paintComponent(graphics);
        if (barColor == null || fill == null || !fill.isLimited()) {
            return;
        }
        Graphics2D g2 = (Graphics2D) graphics.create();
        int inset = 3;
        int barX = inset;
        int barY = inset;
        int barWidth = getWidth() - (inset * 2);
        int barHeight = getHeight() - (inset * 2);
        if (barWidth > 1 && barHeight > 1) {
            g2.setColor(trackColor);
            g2.fillRect(barX, barY, barWidth, barHeight);
            int filled = (int) Math.round(barWidth * fill.getRemainingFraction());
            if (filled > 0) {
                g2.setColor(barColor);
                g2.fillRect(barX, barY, filled, barHeight);
            }
            g2.setColor(barColor.darker());
            g2.drawRect(barX, barY, barWidth - 1, barHeight - 1);
        }
        g2.dispose();
    }
}
