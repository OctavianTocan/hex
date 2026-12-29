package local.h4x.editor;

import android.app.Activity;
import android.os.Bundle;
import android.text.InputType;
import android.view.inputmethod.*;
import android.widget.*;

/** Disposable host. Only preset examples, no storage, network or clipboard. */
public final class Editor extends Activity {
    private String mode = "normal";
    private EditText field;
    private TextView state;

    @Override public void onCreate(Bundle saved) {
        super.onCreate(saved);
        LinearLayout form = new LinearLayout(this);
        form.setOrientation(LinearLayout.VERTICAL);
        form.setPadding(24,130,24,0);
        state = new TextView(this);
        field = new EditText(this) {
            @Override protected void onSelectionChanged(int a, int b) {
                super.onSelectionChanged(a,b);
                if (state != null) state.setText("selection " + a + " " + b + " " + mode + " [" + getText().toString().replace(" ","·") + "]");
            }
            @Override public InputConnection onCreateInputConnection(EditorInfo info) {
                InputConnection real = super.onCreateInputConnection(info);
                if (real == null || mode.equals("normal")) return real;
                String behavior = mode;
                return new InputConnectionWrapper(real,false) {
                    @Override public boolean commitText(CharSequence text, int cursor) {
                        if (!behavior.equals("refuse")) return super.commitText(text, cursor);
                        if (text.length() > 0) state.setText("selection 0 0 refused []");
                        return false;
                    }
                    @Override public boolean setSelection(int a,int b) {
                        return !behavior.equals("deny") && super.setSelection(a,b);
                    }
                    @Override public CharSequence getTextBeforeCursor(int n,int f) {
                        return super.getTextBeforeCursor(behavior.equals("short") ? Math.min(n,3) : n,f);
                    }
                    @Override public SurroundingText getSurroundingText(int l,int r,int f) {
                        return behavior.equals("short") ? null : super.getSurroundingText(l,r,f);
                    }
                    @Override public boolean replaceText(int a,int b,CharSequence text,int cursor,TextAttribute attr) {
                        if (behavior.equals("reject")) return false;
                        if (!behavior.equals("delay")) return super.replaceText(a,b,text,cursor,attr);
                        postDelayed(() -> super.replaceText(a,b,text,cursor,attr),180);
                        return true;
                    }
                };
            }
        };
        field.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_AUTO_CORRECT);
        form.addView(field);
        form.addView(state);
        LinearLayout row = null;
        int i = 0;
        for (String id : new String[]{"end","gap","hola","empty","revisit","deny","delay","short","reject","middle","clock","spanish"}) {
            if (i++ % 4 == 0) { row = new LinearLayout(this); form.addView(row); }
            Button button = new Button(this);
            button.setText(id);
            button.setAllCaps(false);
            button.setOnClickListener(v -> seed(id));
            row.addView(button,new LinearLayout.LayoutParams(0,-2,1));
        }
        // Move the real editor caret without inviting Android's spelling popup
        // to intercept the next tap. The IME still receives onUpdateSelection.
        Button revisit = new Button(this);
        revisit.setText("Return to first word fragment");
        revisit.setOnClickListener(v -> {
            if (field.getText().toString().equals("We can mee tomorrow.")) field.setSelection(9);
        });
        form.addView(revisit);
        LinearLayout prompts = new LinearLayout(this);
        for (String id : new String[]{"thanks","help","let","private"}) {
            Button button = new Button(this);
            button.setText(id);
            button.setAllCaps(false);
            button.setOnClickListener(v -> seed(id));
            prompts.addView(button,new LinearLayout.LayoutParams(0,-2,1));
        }
        form.addView(prompts);
        Button refuse = new Button(this);
        refuse.setText("Refuse dictation");
        refuse.setAllCaps(false);
        refuse.setOnClickListener(v -> seed("refuse"));
        form.addView(refuse);
        setContentView(form);
        seed("gap");
    }

    private void seed(String id) {
        mode = java.util.Set.of("deny","delay","short","reject","refuse").contains(id) ? id : "normal";
        field.setImeOptions(EditorInfo.IME_ACTION_DONE | (id.equals("private")
            ? EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING : 0));
        String sample = switch (id) {
            case "thanks", "private" -> "Thank you so|";
            case "help" -> "Can you help|";
            case "let" -> "Let me|";
            case "empty","refuse" -> "|";
            case "revisit" -> "We can mee tomorrow.|";
            case "end" -> "hello|";
            case "gap" -> "hello| next";
            case "hola" -> "hola| mañana";
            case "deny","delay","reject","short","middle" -> "We can me|t tomorrow.";
            case "clock" -> "12|";
            case "spanish" -> "Quiero escri| mañana.";
            default -> "We can mee| tomorrow.";
        };
        field.requestFocus();
        field.setText(sample.replace("|",""));
        field.setSelection(sample.indexOf('|'));
        if (id.equals("refuse")) state.setText("selection 0 0 refuse []");
        InputMethodManager imm = getSystemService(InputMethodManager.class);
        imm.restartInput(field);
        field.post(() -> imm.showSoftInput(field,0));
    }
}
