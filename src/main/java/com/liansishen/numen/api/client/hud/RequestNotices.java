package com.liansishen.numen.api.client.hud;

import java.util.HashSet;
import java.util.Set;

import com.liansishen.numen.api.client.agent.ClientContacts;
import com.liansishen.numen.api.client.agent.ContactData.Request;
import com.liansishen.numen.api.client.screen.chat.ContactLook;
import com.liansishen.numen.api.client.ui.NumenToasts;
import com.liansishen.numen.api.compat.client.ClientMc;
import com.liansishen.numen.api.data.ModLanguageData.Keys;

/**
 * 申请抵达时的 HUD 通知（使用 {@link ContactLook#requestWhat} 避免反向依赖 {@code RequestsView}）。
 */
public final class RequestNotices {

    private final ClientContacts contacts;
    private Set<String> told;

    private RequestNotices(ClientContacts contacts) {
        this.contacts = contacts;
    }

    public static void watch(ClientContacts contacts) {
        RequestNotices notices = new RequestNotices(contacts);
        contacts.onChange(notices::check);
    }

    private void check() {
        if (!contacts.requestsLoaded()) {
            return;
        }
        Set<String> waiting = new HashSet<>();
        for (Request request : contacts.awaiting()) {
            waiting.add(request.id());
        }
        if (told == null) {
            if (!waiting.isEmpty()) {
                NumenHudToasts.push(
                    NumenToasts.Severity.INFO,
                    ClientMc.i18n(Keys.CONTACTS_REQUESTS_PENDING, waiting.size()));
            }
        } else {
            for (Request request : contacts.awaiting()) {
                if (!told.contains(request.id())) {
                    NumenHudToasts.push(
                        NumenToasts.Severity.INFO,
                        ClientMc.i18n(Keys.CONTACTS_REQUEST_ARRIVED, ContactLook.requestWhat(contacts, request)));
                }
            }
        }
        told = waiting;
    }
}
