package app;

import client.Discovery;

import javax.swing.BorderFactory;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JList;
import javax.swing.JPanel;
import javax.swing.JPasswordField;
import javax.swing.JScrollPane;
import javax.swing.JTextField;
import javax.swing.ListCellRenderer;
import javax.swing.border.EmptyBorder;
import javax.swing.plaf.basic.BasicScrollBarUI;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.Rectangle;
import java.awt.event.FocusAdapter;
import java.awt.event.FocusEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;

/** Các thành phần Swing tự vẽ phẳng, bo góc, đúng bảng màu của {@link Theme}. */
final class Ui {
    private Ui() {}

    private static Graphics2D aa(Graphics g) {
        Graphics2D g2 = (Graphics2D) g.create();
        g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        return g2;
    }

    // ---------------------------------------------------------------- bố cục

    /** Cột dọc: thêm thành phần với khoảng cách phía trên theo lưới 4px, giãn hết chiều ngang. */
    static final class Column extends JPanel {
        Column() {
            setOpaque(false);
            setLayout(new BoxLayout(this, BoxLayout.Y_AXIS));
        }

        Column add(JComponent c, int gapAbove) {
            if (getComponentCount() > 0 && gapAbove > 0) {
                add(javax.swing.Box.createVerticalStrut(gapAbove));
            }
            c.setAlignmentX(LEFT_ALIGNMENT);
            // Giãn hết chiều ngang; chiều cao do cột quyết định (cột nằm ở NORTH nên luôn bằng chiều cao ưu tiên).
            c.setMaximumSize(new Dimension(Integer.MAX_VALUE, Integer.MAX_VALUE));
            super.add(c);
            return this;
        }
    }

    static class RoundedPanel extends JPanel {
        private final Color fill;
        private final int radius;

        RoundedPanel(Color fill, int radius) {
            this.fill = fill;
            this.radius = radius;
            setOpaque(false);
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = aa(g);
            g2.setColor(fill);
            g2.fillRoundRect(0, 0, getWidth(), getHeight(), radius * 2, radius * 2);
            g2.dispose();
            super.paintComponent(g);
        }
    }

    // ---------------------------------------------------------------- nút

    static final class FlatButton extends JButton {
        private boolean primary;
        private boolean hover;

        FlatButton(String text, boolean primary) {
            super(text);
            setContentAreaFilled(false);
            setBorderPainted(false);
            setFocusPainted(false);
            setOpaque(false);
            setFont(Theme.UI_MEDIUM);
            setBorder(new EmptyBorder(10, 16, 10, 16));
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            setPrimary(primary);
            addMouseListener(new MouseAdapter() {
                @Override public void mouseEntered(MouseEvent e) { hover = true; repaint(); }
                @Override public void mouseExited(MouseEvent e) { hover = false; repaint(); }
            });
        }

        void setPrimary(boolean primary) {
            this.primary = primary;
            setForeground(primary ? Theme.BG : Theme.TEXT);
            repaint();
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = aa(g);
            boolean pressed = getModel().isPressed();
            Color fill;
            if (primary) {
                fill = !isEnabled() ? new Color(0x55555B) : pressed ? new Color(0xC4C4CA) : hover ? Color.WHITE : Theme.TEXT;
            } else {
                fill = pressed ? Theme.BORDER : hover ? new Color(0x34343A) : Theme.RAISED;
            }
            g2.setColor(fill);
            g2.fillRoundRect(0, 0, getWidth(), getHeight(), 16, 16);
            if (isFocusOwner()) {
                g2.setColor(Theme.ACCENT);
                g2.drawRoundRect(0, 0, getWidth() - 1, getHeight() - 1, 16, 16);
            }
            g2.dispose();
            super.paintComponent(g);
        }
    }

    // ---------------------------------------------------------------- ô nhập

    private static void paintFieldBackground(Graphics g, JComponent c) {
        Graphics2D g2 = aa(g);
        g2.setColor(Theme.BG);
        g2.fillRoundRect(0, 0, c.getWidth(), c.getHeight(), 16, 16);
        g2.setColor(c.hasFocus() ? Theme.ACCENT : Theme.BORDER);
        g2.drawRoundRect(0, 0, c.getWidth() - 1, c.getHeight() - 1, 16, 16);
        g2.dispose();
    }

    private static void styleField(javax.swing.text.JTextComponent c) {
        c.setOpaque(false);
        c.setForeground(Theme.TEXT);
        c.setDisabledTextColor(Theme.TEXT2);
        c.setCaretColor(Theme.TEXT);
        c.setSelectionColor(new Color(0x3A5A4C));
        c.setSelectedTextColor(Theme.TEXT);
        c.setFont(Theme.MONO);
        c.setBorder(new EmptyBorder(10, 12, 10, 12));
        c.addFocusListener(new FocusAdapter() {
            @Override public void focusGained(FocusEvent e) { c.repaint(); }
            @Override public void focusLost(FocusEvent e) { c.repaint(); }
        });
    }

    static final class Field extends JTextField {
        private final String hint;

        Field(String text, String hint) {
            super(text);
            this.hint = hint;
            styleField(this);
        }

        @Override
        protected void paintComponent(Graphics g) {
            paintFieldBackground(g, this);
            super.paintComponent(g);
            if (getText().isEmpty() && hint != null) {
                Graphics2D g2 = aa(g);
                g2.setFont(getFont());
                g2.setColor(Theme.MUTED);
                int y = (getHeight() + g2.getFontMetrics().getAscent() - g2.getFontMetrics().getDescent()) / 2;
                g2.drawString(hint, getInsets().left, y);
                g2.dispose();
            }
        }
    }

    static final class PasswordField extends JPasswordField {
        PasswordField() {
            styleField(this);
        }

        @Override
        protected void paintComponent(Graphics g) {
            paintFieldBackground(g, this);
            super.paintComponent(g);
        }
    }

    // ---------------------------------------------------------------- trạng thái

    /** Chấm tròn nhỏ: dấu riêng của app, chỉ dùng cho trạng thái "cho phép điều khiển". */
    static final class StatusDot extends JComponent {
        private Color color = Theme.MUTED;

        StatusDot() {
            setPreferredSize(new Dimension(10, 10));
        }

        void setColor(Color c) {
            color = c;
            repaint();
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = aa(g);
            g2.setColor(color);
            g2.fillOval(0, 0, 10, 10);
            g2.dispose();
        }
    }

    // ---------------------------------------------------------------- danh sách máy

    static final class HostList extends JList<Discovery.Host> {
        private String hint = "";

        HostList(javax.swing.ListModel<Discovery.Host> model) {
            super(model);
            setOpaque(false);
            setSelectionMode(javax.swing.ListSelectionModel.SINGLE_SELECTION);
            setCellRenderer(new HostRenderer());
            setFixedCellHeight(40);
        }

        void setHint(String hint) {
            this.hint = hint;
            repaint();
        }

        @Override
        protected void paintComponent(Graphics g) {
            super.paintComponent(g);
            if (getModel().getSize() == 0 && !hint.isEmpty()) {
                Graphics2D g2 = aa(g);
                g2.setFont(Theme.UI);
                g2.setColor(Theme.MUTED);
                int w = g2.getFontMetrics().stringWidth(hint);
                g2.drawString(hint, (getWidth() - w) / 2, 28);
                g2.dispose();
            }
        }
    }

    private static final class HostRenderer extends JPanel implements ListCellRenderer<Discovery.Host> {
        private final javax.swing.JLabel name = new javax.swing.JLabel();
        private final javax.swing.JLabel via = new javax.swing.JLabel();
        private final javax.swing.JLabel ip = new javax.swing.JLabel();
        private boolean selected;

        HostRenderer() {
            setLayout(new BorderLayout(12, 0));
            setOpaque(false);
            setBorder(new EmptyBorder(0, 12, 0, 12));
            name.setFont(Theme.UI);
            name.setForeground(Theme.TEXT);
            via.setFont(Theme.SMALL);
            via.setForeground(Theme.MUTED);
            ip.setFont(Theme.MONO_SMALL);
            ip.setForeground(Theme.TEXT2);
            JPanel left = new JPanel(new java.awt.FlowLayout(java.awt.FlowLayout.LEFT, 8, 0));
            left.setOpaque(false);
            left.add(name);
            left.add(via);
            add(left, BorderLayout.CENTER);
            add(ip, BorderLayout.EAST);
        }

        @Override
        public Component getListCellRendererComponent(JList<? extends Discovery.Host> list,
                Discovery.Host h, int index, boolean isSelected, boolean focus) {
            name.setText(h.name());
            via.setText(h.via());
            ip.setText(h.ip());
            selected = isSelected;
            return this;
        }

        @Override
        protected void paintComponent(Graphics g) {
            if (selected) {
                Graphics2D g2 = aa(g);
                g2.setColor(Theme.RAISED);
                g2.fillRoundRect(0, 0, getWidth(), getHeight(), 12, 12);
                g2.dispose();
            }
            super.paintComponent(g);
        }
    }

    // ---------------------------------------------------------------- cuộn

    static JScrollPane scroll(Component view) {
        JScrollPane sp = new JScrollPane(view);
        sp.setBorder(BorderFactory.createEmptyBorder());
        sp.setOpaque(false);
        sp.getViewport().setOpaque(false);
        sp.getVerticalScrollBar().setUI(new ThinScrollBarUI());
        sp.getVerticalScrollBar().setPreferredSize(new Dimension(10, 0));
        sp.setHorizontalScrollBarPolicy(JScrollPane.HORIZONTAL_SCROLLBAR_NEVER);
        return sp;
    }

    private static final class ThinScrollBarUI extends BasicScrollBarUI {
        @Override protected JButton createDecreaseButton(int o) { return zero(); }
        @Override protected JButton createIncreaseButton(int o) { return zero(); }

        private static JButton zero() {
            JButton b = new JButton();
            Dimension d = new Dimension(0, 0);
            b.setPreferredSize(d);
            b.setMinimumSize(d);
            b.setMaximumSize(d);
            return b;
        }

        @Override protected void paintTrack(Graphics g, JComponent c, Rectangle r) { }

        @Override
        protected void paintThumb(Graphics g, JComponent c, Rectangle r) {
            if (r.isEmpty() || !scrollbar.isEnabled()) return;
            Graphics2D g2 = aa(g);
            g2.setColor(isThumbRollover() ? Theme.MUTED : Theme.BORDER);
            g2.fillRoundRect(r.x + 2, r.y + 2, r.width - 4, r.height - 4, 6, 6);
            g2.dispose();
        }
    }
}
