package com.liansishen.numen.api.contact;

import java.util.Set;
import java.util.function.Consumer;

import com.liansishen.numen.api.social.Message;
import com.liansishen.numen.api.social.Party;

public sealed interface Notice {

    Set<Party> concerned();

    interface Sink extends Consumer<Notice> {}

    record Posted(String chat, Message message, Set<Party> concerned) implements Notice {

        public Posted {
            concerned = Set.copyOf(concerned);
        }
    }

    record ChatChanged(String chat, Set<Party> concerned) implements Notice {

        public ChatChanged {
            concerned = Set.copyOf(concerned);
        }
    }

    record ReadMoved(String chat, Party party, long seq, Set<Party> concerned) implements Notice {

        public ReadMoved {
            concerned = Set.copyOf(concerned);
        }
    }

    record RequestsChanged(Set<Party> concerned) implements Notice {

        public RequestsChanged {
            concerned = Set.copyOf(concerned);
        }
    }
}
