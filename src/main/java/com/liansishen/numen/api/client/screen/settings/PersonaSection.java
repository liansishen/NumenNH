package com.liansishen.numen.api.client.screen.settings;


import com.liansishen.numen.api.compat.client.ClientMc;
import com.liansishen.numen.api.client.agent.ClientCompanions;
import com.liansishen.numen.api.client.agent.ClientLibraries;
import com.liansishen.numen.api.client.ui.IDrawSurface;
import com.liansishen.numen.api.client.ui.NumenTheme;
import com.liansishen.numen.api.client.ui.mc.Sprites;
import com.liansishen.numen.api.client.ui.widget.UiRoot;
import com.liansishen.numen.api.data.ModLanguageData;
import com.liansishen.numen.api.mind.LibraryDesk;
import com.liansishen.numen.api.mind.Slot;
import com.liansishen.numen.shaded.gson.JsonObject;
import net.minecraft.util.IChatComponent;
import com.liansishen.numen.api.compat.McText;

/**
 * 人设:库目录里的 .md 文件。进页先重扫(外部编辑器的修改即时可见),页头右端的 ↻ 也是重扫。
 * 行尾的勾 = 面板对着的那只同伴的人设;换绑是活切,解绑回默认人设。
 */
final class PersonaSection extends LibrarySection<ClientLibraries.Persona> {

    PersonaSection(Host host) {
        super(host);
    }

    @Override
    String title() {
        return ClientMc.i18n("numen.settings.nav.persona");
    }

    @Override
    protected void ask() {
        rescan();
    }

    private static void rescan() {
        ClientCompanions.library().request(LibraryDesk.PERSONA, LibraryDesk.RELOAD, new JsonObject());
    }

    @Override
    protected LibraryListPanel<ClientLibraries.Persona> makeList() {
        return new LibraryListPanel<ClientLibraries.Persona>(
                ClientLibraries::personas,
                // 正文预览压成单行(MD 里的换行在一行里没有意义)
                p -> new LibraryListPanel.Row(p.name(), meta(p.base(), p.oneLine()), false, bound(Slot.PERSONA, p.id())),
                p -> McText.translatable("numen.persona.delete_confirm", p.name()).getUnformattedText(),
                p -> ClientCompanions.library().delete(LibraryDesk.PERSONA, p.id()),
                p -> {
                    PersonaFormPanel.Draft d = new PersonaFormPanel.Draft();
                    d.name = p.name();
                    d.text = p.text();
                    open(p.id(), d);
                })
                .withList("numen.persona.add", "numen.persona.empty", () -> open(null, new PersonaFormPanel.Draft()))
                .withMenu(p -> updateMenu(LibraryDesk.PERSONA, p.base()))
                .withRowToggle(p -> p.base().enabled(), p -> flip(LibraryDesk.PERSONA, p.base()))
                .withBind(p -> bind(Slot.PERSONA, p.id()), p -> bind(Slot.PERSONA, null))
                .withHeaderAction(Sprites.REFRESH, ClientMc.i18n(ModLanguageData.Keys.LIBRARY_RELOAD), PersonaSection::rescan)
                .following(LibraryDesk.PERSONA);
    }

    /** 推进表单页:{@code editId} 为 {@code null} 是新建;带 id 的改那一条,改名只改它的名字,id 不变。 */
    private void open(String editId, PersonaFormPanel.Draft draft) {
        PersonaFormPanel form = new PersonaFormPanel(d -> {
            JsonObject body = new JsonObject();
            if (editId != null) {
                body.addProperty("id", editId);
            }
            body.addProperty("name", d.name.trim());
            body.addProperty("text", d.text.trim());
            ClientCompanions.library().put(LibraryDesk.PERSONA, body);
            host.pop();
        }, host::pop);
        host.push(new FormPage(host, title(), editId == null ? ClientMc.i18n("numen.persona.add") : draft.name,
                new FormPage.Form() {
                    @Override public void build(int x, int y, int w, int h, UiRoot.Viewport window) {
                        form.open(draft);
                        form.build(x, y, w, h);
                    }
                    @Override public void render(IDrawSurface s, NumenTheme.Colors c, int mx, int my, long now) { form.render(s, c, mx, my, now); }
                    @Override public boolean mouseClicked(double mx, double my, int button) { return form.mouseClicked(mx, my, button); }
                    @Override public boolean mouseScrolled(double mx, double my, double amount) { return form.mouseScrolled(mx, my, amount); }
                    @Override public boolean mouseDragged(double mx, double my, double dx, double dy) { return form.mouseDragged(mx, my, dx, dy); }
                    @Override public boolean mouseReleased(double mx, double my, int button) { return form.mouseReleased(mx, my, button); }
                    @Override public boolean keyPressed(int keyCode, int modifiers) { return form.keyPressed(keyCode, modifiers); }
                    @Override public boolean charTyped(char ch) { return form.charTyped(ch); }
                }));
    }
}
