package com.loopy.shoestore.ui.common;

import com.loopy.shoestore.common.BusinessException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import javax.swing.JOptionPane;
import javax.swing.SwingWorker;
import java.awt.Component;
import java.awt.Cursor;
import java.util.concurrent.ExecutionException;
import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * SwingWorker helper that executes DB / PDF / Excel work off the Event Dispatch Thread (EDT)
 * while managing wait cursor and user-friendly exception reporting.
 */
public final class AsyncTask {

    private static final Logger log = LoggerFactory.getLogger(AsyncTask.class);

    private AsyncTask() {
    }

    public static <T> void run(Component parent, Supplier<T> backgroundTask, Consumer<T> onSuccess) {
        run(parent, backgroundTask, onSuccess, null);
    }

    public static <T> void run(Component parent, Supplier<T> backgroundTask, Consumer<T> onSuccess, Runnable onFinally) {
        if (parent != null) {
            parent.setCursor(Cursor.getPredefinedCursor(Cursor.WAIT_CURSOR));
        }

        new SwingWorker<T, Void>() {
            @Override
            protected T doInBackground() {
                return backgroundTask.get();
            }

            @Override
            protected void done() {
                if (parent != null) {
                    parent.setCursor(Cursor.getDefaultCursor());
                }
                try {
                    T result = get();
                    if (onSuccess != null) {
                        onSuccess.accept(result);
                    }
                } catch (InterruptedException ie) {
                    Thread.currentThread().interrupt();
                } catch (ExecutionException ee) {
                    Throwable cause = ee.getCause() != null ? ee.getCause() : ee;
                    handleError(parent, cause);
                } finally {
                    if (onFinally != null) {
                        onFinally.run();
                    }
                }
            }
        }.execute();
    }

    public static void runVoid(Component parent, Runnable backgroundTask, Runnable onSuccess) {
        run(parent, () -> {
            backgroundTask.run();
            return null;
        }, ignored -> {
            if (onSuccess != null) {
                onSuccess.run();
            }
        });
    }

    public static void handleError(Component parent, Throwable cause) {
        if (cause instanceof BusinessException) {
            JOptionPane.showMessageDialog(parent, cause.getMessage(), "Thông báo", JOptionPane.WARNING_MESSAGE);
        } else {
            log.error("Unexpected UI action error", cause);
            JOptionPane.showMessageDialog(
                    parent,
                    "Đã xảy ra lỗi hệ thống:\n" + cause.getMessage(),
                    "Lỗi",
                    JOptionPane.ERROR_MESSAGE
            );
        }
    }
}
