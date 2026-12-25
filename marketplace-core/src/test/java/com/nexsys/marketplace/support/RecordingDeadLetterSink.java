package com.nexsys.marketplace.support;

import com.nexsys.marketplace.shared.inbox.domain.DeadLetter;
import com.nexsys.marketplace.shared.inbox.domain.DeadLetterSink;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

/** Sumidero de DLQ de pruebas (WF-30): registra los mensajes derivados. */
public class RecordingDeadLetterSink implements DeadLetterSink {

    private final List<DeadLetter> letters = new CopyOnWriteArrayList<>();

    @Override
    public void deadLetter(DeadLetter letter) {
        letters.add(letter);
    }

    public List<DeadLetter> letters() {
        return List.copyOf(letters);
    }

    public void reset() {
        letters.clear();
    }
}
