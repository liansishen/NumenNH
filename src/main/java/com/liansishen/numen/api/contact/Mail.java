package com.liansishen.numen.api.contact;

import java.util.UUID;

import com.liansishen.numen.api.db.Tx;
import com.liansishen.numen.api.social.MessageRef;

@FunctionalInterface
public interface Mail {

    void point(Tx tx, UUID companion, MessageRef message);
}
