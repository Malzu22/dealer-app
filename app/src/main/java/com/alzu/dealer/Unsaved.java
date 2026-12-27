package com.alzu.dealer;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.DialogInterface;
import android.view.View;
import android.view.ViewGroup;
import android.widget.CompoundButton;
import android.widget.EditText;
import android.widget.Spinner;

/** Notices typing that hasn't been saved, so leaving a form asks first. */
final class Unsaved {
    private final Activity a;
    private String start;
    /** Anything else that counts as typed, such as the chosen buyer. */
    String extra = "", extraStart = "";

    Unsaved(Activity a) {
        this.a = a;
        saved();
    }

    /** What's on screen now is saved. */
    void saved() {
        start = typed();
        extraStart = extra;
    }

    boolean any() {
        return !typed().equals(start) || !extra.equals(extraStart);
    }

    private String typed() {
        StringBuilder b = new StringBuilder();
        collect(a.findViewById(android.R.id.content), b);
        return b.toString();
    }

    private static void collect(View v, StringBuilder b) {
        if (v instanceof EditText) b.append(((EditText) v).getText()).append('\u0001');
        else if (v instanceof Spinner) b.append(((Spinner) v).getSelectedItemPosition()).append('\u0001');
        else if (v instanceof CompoundButton) b.append(((CompoundButton) v).isChecked()).append('\u0001');
        else if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) collect(g.getChildAt(i), b);
        }
    }

    /** Asks when there's something to lose, then runs leave. */
    void ask(final Runnable leave) {
        if (!any()) {
            leave.run();
            return;
        }
        new AlertDialog.Builder(a)
                .setTitle("Leave without saving?")
                .setMessage("What you typed here isn't saved yet.")
                .setPositiveButton("Keep editing", null)
                .setNegativeButton("Leave", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface d, int w) {
                        leave.run();
                    }
                })
                .show();
    }
}
