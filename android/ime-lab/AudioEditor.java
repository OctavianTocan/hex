package local.h4x.editor;

import android.app.Activity;
import android.media.MediaMetadataRetriever;
import android.os.Bundle;
import android.text.InputType;
import android.view.inputmethod.*;
import android.widget.*;
import java.io.InputStream;
import java.util.Set;

/** An isolated rich-content receiver. Only synthetic fixture text; no saved audio, network, messaging or send handler. */
public final class AudioEditor extends Activity {
    private static final String FIXTURE = "Synthetic unsent draft";
    private static final String MIME = "audio/mp4";
    private String mode = "accept";
    private EditText editor;
    private TextView report;
    private int calls, accepted, readBytes, actionCalls, sendKeys;
    private long duration;
    private boolean grant, validAudio;
    private String result = "waiting";

    @Override public void onCreate(Bundle saved) {
        super.onCreate(saved);
        LinearLayout form = new LinearLayout(this);
        form.setOrientation(LinearLayout.VERTICAL);
        form.setPadding(24, 88, 24, 0);
        report = new TextView(this);
        editor = new EditText(this) {
            @Override public InputConnection onCreateInputConnection(EditorInfo info) {
                InputConnection underlying = super.onCreateInputConnection(info);
                if (underlying == null) return null;
                final String behavior = mode;
                info.contentMimeTypes = (behavior.equals("accept") || behavior.equals("refuse"))
                    ? new String[]{ MIME } : new String[0];
                return new InputConnectionWrapper(underlying, false) {
                    @Override public boolean commitContent(InputContentInfo content, int flags, Bundle opts) {
                        calls++;
                        // No URI grant is requested by an editor that refused content or advertised no MIME type.
                        if (!behavior.equals("accept") || !mode.equals(behavior) || !FIXTURE.equals(editor.getText().toString())) {
                            result = "refused"; show(); return false;
                        }
                        if (!content.getDescription().hasMimeType(MIME) ||
                                (flags & InputConnection.INPUT_CONTENT_GRANT_READ_URI_PERMISSION) == 0) {
                            result = "wrong MIME or missing grant flag"; show(); return false;
                        }
                        try {
                            content.requestPermission(); grant = true;
                            // Read bytes through the granted URI; a real failure can't be mistaken for an attachment.
                            try (InputStream input = getContentResolver().openInputStream(content.getContentUri())) {
                                if (input == null) throw new IllegalStateException("missing stream");
                                byte[] chunk = new byte[4096]; int n;
                                while ((n = input.read(chunk)) != -1) {
                                    readBytes += n;
                                    if (readBytes > 1024 * 1024) throw new IllegalStateException("use a short synthetic sample");
                                }
                            }
                            MediaMetadataRetriever metadata = new MediaMetadataRetriever();
                            try {
                                metadata.setDataSource(AudioEditor.this, content.getContentUri());
                                duration = Long.parseLong(metadata.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION));
                                validAudio = "yes".equals(metadata.extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_AUDIO));
                            } finally { metadata.release(); }
                            if (readBytes == 0 || !validAudio || duration <= 0) throw new IllegalStateException("empty or invalid audio");
                            accepted++; result = "accepted"; return true;
                        } catch (Exception problem) {
                            result = "read failed: " + problem.getClass().getSimpleName(); return false;
                        } finally {
                            if (grant) content.releasePermission();
                            show();
                        }
                    }
                    @Override public boolean performEditorAction(int actionCode) {
                        actionCalls++; show(); return true; // Observe attempted sends without sending anything.
                    }
                    @Override public boolean sendKeyEvent(android.view.KeyEvent event) {
                        if (event.getKeyCode() == android.view.KeyEvent.KEYCODE_ENTER && event.getAction() == android.view.KeyEvent.ACTION_DOWN) {
                            sendKeys++; show(); return true;
                        }
                        return super.sendKeyEvent(event);
                    }
                };
            }
        };
        editor.setOnEditorActionListener((view, action, event) -> { actionCalls++; show(); return true; });
        editor.addTextChangedListener(new android.text.TextWatcher() {
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            public void onTextChanged(CharSequence s, int start, int before, int count) { show(); }
            public void afterTextChanged(android.text.Editable s) {}
        });
        form.addView(editor); form.addView(report);
        LinearLayout buttons = new LinearLayout(this);
        for (String id : new String[]{"accept", "unsupported", "refuse", "secure"}) {
            Button b = new Button(this); b.setText(id); b.setAllCaps(false);
            b.setOnClickListener(v -> seed(id)); buttons.addView(b, new LinearLayout.LayoutParams(0,-2,1));
        }
        form.addView(buttons); setContentView(form);
        String requested = getIntent().getStringExtra("mode");
        seed(requested != null && Set.of("accept","unsupported","refuse","secure").contains(requested) ? requested : "accept");
    }

    private void seed(String selected) {
        mode = selected; calls = accepted = readBytes = actionCalls = sendKeys = 0;
        duration = 0; grant = validAudio = false; result = "waiting";
        editor.setInputType(InputType.TYPE_CLASS_TEXT | (mode.equals("secure") ? InputType.TYPE_TEXT_VARIATION_PASSWORD : InputType.TYPE_TEXT_FLAG_AUTO_CORRECT | InputType.TYPE_TEXT_FLAG_MULTI_LINE));
        editor.setImeOptions(EditorInfo.IME_ACTION_SEND);
        editor.requestFocus(); editor.setText(FIXTURE); editor.setSelection(FIXTURE.length());
        show();
        InputMethodManager imm = getSystemService(InputMethodManager.class);
        imm.restartInput(editor); editor.post(() -> imm.showSoftInput(editor,0));
    }
    private void show() {
        if (editor == null || report == null) return;
        report.setText("audio mode=" + mode + " result=" + result + " calls=" + calls + " accepted=" + accepted +
            " grant=" + grant + " bytes=" + readBytes + " durationMs=" + duration + " hasAudio=" + validAudio +
            " draftUnchanged=" + FIXTURE.equals(editor.getText().toString()) + " editorActions=" + actionCalls + " enterKeys=" + sendKeys);
    }
}
