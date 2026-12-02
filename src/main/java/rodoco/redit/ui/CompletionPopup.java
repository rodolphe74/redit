package rodoco.redit.ui;

import java.awt.Dimension;
import java.awt.Font;
import java.awt.Rectangle;
import java.awt.event.KeyEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

import javax.swing.BorderFactory;
import javax.swing.DefaultListModel;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JPopupMenu;
import javax.swing.JScrollPane;
import javax.swing.ListSelectionModel;
import javax.swing.event.MenuKeyEvent;
import javax.swing.event.MenuKeyListener;

import org.eclipse.lsp4j.CompletionItem;

public class CompletionPopup extends JPopupMenu {

	private static final long serialVersionUID = -4294056817874557750L;
	private static final int MAX_VISIBLE_ROWS = 15;
	private static final int POPUP_WIDTH = 280;

	private final DefaultListModel<CompletionItem> model = new DefaultListModel<>();
	private final JList<CompletionItem> list = new JList<>(model);
	private final JScrollPane scrollPane;
	private final List<CompletionItem> allItems = new ArrayList<>();
	private final Consumer<String> onItemSelected;

	public CompletionPopup(Consumer<String> onItemSelected) {
		this.onItemSelected = onItemSelected;
		setFocusable(false);
		setBorder(BorderFactory.createEmptyBorder(2, 2, 2, 2));

		list.setFont(new Font("Monospaced", Font.PLAIN, 13));
		list.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
		list.setFocusable(false);

		list.setCellRenderer((lst, value, index, isSelected, cellHasFocus) -> {
			JLabel label = new JLabel(value != null ? value.getLabel() : "");
			label.setFont(lst.getFont());
			label.setBorder(BorderFactory.createEmptyBorder(2, 6, 2, 6));
			label.setOpaque(true);
			if (isSelected) {
				label.setBackground(lst.getSelectionBackground());
				label.setForeground(lst.getSelectionForeground());
			} else {
				label.setBackground(lst.getBackground());
				label.setForeground(lst.getForeground());
			}
			return label;
		});

		list.addMouseListener(new MouseAdapter() {
			@Override
			public void mouseClicked(MouseEvent e) {
				if (e.getClickCount() == 2) {
					confirmSelection();
				}
			}
		});

		addMenuKeyListener(new MenuKeyListener() {
			@Override
			public void menuKeyPressed(MenuKeyEvent e) {
				if (handleKeyPressed(e)) {
					e.consume();
				}
			}

			@Override
			public void menuKeyReleased(MenuKeyEvent e) {
			}

			@Override
			public void menuKeyTyped(MenuKeyEvent e) {
			}
		});

		scrollPane = new JScrollPane(list);
		scrollPane.setBorder(null);
		scrollPane.setHorizontalScrollBarPolicy(JScrollPane.HORIZONTAL_SCROLLBAR_NEVER);
		scrollPane.setVerticalScrollBarPolicy(JScrollPane.VERTICAL_SCROLLBAR_AS_NEEDED);
		add(scrollPane);
	}

	public void setItems(List<CompletionItem> items) {
		allItems.clear();
		if (items != null) {
			allItems.addAll(items);
		}
	}

	private static final int MAX_FILTER_RESULTS = 150;

	public void filter(String prefix) {
		String lowerPrefix = prefix != null ? prefix.toLowerCase() : "";
		model.clear();

		int added = 0;
		for (CompletionItem item : allItems) {
			if (item == null) {
				continue;
			}
			String key = item.getFilterText() != null ? item.getFilterText() : item.getLabel();
			if (key != null && (lowerPrefix.isEmpty() || key.toLowerCase()
				.startsWith(lowerPrefix))) {
				model.addElement(item);
				added++;
				if (added >= MAX_FILTER_RESULTS) {
					break;
				}
			}
		}

		if (!model.isEmpty()) {
			list.setSelectedIndex(0);
			list.ensureIndexIsVisible(0);

			int visibleRows = Math.min(model.size(), MAX_VISIBLE_ROWS);
			list.setVisibleRowCount(visibleRows);

			Rectangle cellBounds = list.getCellBounds(0, 0);
			int rowHeight = cellBounds != null && cellBounds.height > 0 ? cellBounds.height : 22;
			Dimension desiredScrollSize = new Dimension(POPUP_WIDTH, rowHeight * visibleRows);
			if (!desiredScrollSize.equals(scrollPane.getPreferredSize())) {
				scrollPane.setPreferredSize(desiredScrollSize);
				pack();
			}
		} else {
			setVisible(false);
		}
	}

	public boolean isEmpty() {
		return model.isEmpty();
	}

	public void confirmSelection() {
		CompletionItem item = list.getSelectedValue();
		if (item != null) {
			String insert = item.getInsertText() != null ? item.getInsertText() : item.getLabel();
			setVisible(false);
			if (onItemSelected != null && insert != null) {
				onItemSelected.accept(insert);
			}
		}
	}

	public void moveSelection(int delta) {
		int size = model.size();
		if (size == 0) {
			return;
		}
		int current = list.getSelectedIndex();
		int next = current < 0 ? 0 : (current + delta + size) % size;
		list.setSelectedIndex(next);
		list.ensureIndexIsVisible(next);
	}

	public boolean handleKeyPressed(KeyEvent e) {
		if (!isVisible()) {
			return false;
		}
		int code = e.getKeyCode();
		if (code == KeyEvent.VK_DOWN) {
			moveSelection(1);
			return true;
		}
		if (code == KeyEvent.VK_UP) {
			moveSelection(-1);
			return true;
		}
		if (code == KeyEvent.VK_PAGE_DOWN) {
			moveSelection(MAX_VISIBLE_ROWS);
			return true;
		}
		if (code == KeyEvent.VK_PAGE_UP) {
			moveSelection(-MAX_VISIBLE_ROWS);
			return true;
		}
		if (code == KeyEvent.VK_ENTER || code == KeyEvent.VK_TAB) {
			confirmSelection();
			return true;
		}
		if (code == KeyEvent.VK_ESCAPE) {
			setVisible(false);
			return true;
		}
		return false;
	}
}