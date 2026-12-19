package com.dwinovo.numen.api.contact;

import java.util.UUID;

import com.dwinovo.numen.api.db.Tx;
import com.dwinovo.numen.api.social.MessageRef;

@FunctionalInterface
public interface Mail {

    void point(Tx tx, UUID companion, MessageRef message);
}
