package com.liansishen.numen.api.sdk;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import com.liansishen.numen.script.ScriptCatalog;

public final class FunctionBuilder {

    @FunctionalInterface
    public interface ServerBody {

        Object run(ServerCall call, FnArgs args);
    }

    @FunctionalInterface
    public interface ClientBody {

        Object run(ClientCall call, FnArgs args);
    }

    private final String name;
    private String summary = "";
    private final List<ApiFunction.Param> params = new ArrayList<>();
    private Codec<?> returns = Builtin.NOTHING;
    private ScriptCatalog.Kind kind = ScriptCatalog.Kind.VALUE;
    private final List<String> examples = new ArrayList<>();
    private final List<String> notes = new ArrayList<>();
    private final List<String> seeAlso = new ArrayList<>();

    FunctionBuilder(String name) {
        this.name = name;
    }

    public FunctionBuilder summary(String summary) {
        this.summary = summary == null ? "" : summary;
        return this;
    }

    public FunctionBuilder required(String name, Codec<?> type, String doc) {
        return param(name, ApiFunction.Role.REQUIRED, type, doc, null);
    }

    public FunctionBuilder positional(String name, Codec<?> type, String doc, String omitted) {
        return param(name, ApiFunction.Role.OPTIONAL, type, doc, omitted);
    }

    public FunctionBuilder rest(String name, Codec<?> item, String doc) {
        return param(name, ApiFunction.Role.REST, item, doc, null);
    }

    public FunctionBuilder option(String name, Codec<?> type, String doc, String omitted) {
        return param(name, ApiFunction.Role.OPTION, type, doc, omitted);
    }

    @SuppressWarnings("unchecked")
    private FunctionBuilder param(String name, ApiFunction.Role role, Codec<?> type, String doc, String omitted) {
        this.params.add(new ApiFunction.Param(name, role, (Codec<Object>) type, doc, omitted));
        return this;
    }

    public FunctionBuilder returns(Codec<?> type) {
        this.returns = type;
        return this;
    }

    public FunctionBuilder kind(ScriptCatalog.Kind kind) {
        this.kind = kind;
        return this;
    }

    public FunctionBuilder example(String example) {
        this.examples.add(example);
        return this;
    }

    public FunctionBuilder note(String note) {
        this.notes.add(note);
        return this;
    }

    public FunctionBuilder seeAlso(String... functions) {
        this.seeAlso.addAll(Arrays.asList(functions));
        return this;
    }

    public ApiFunction server(ServerBody body) {
        return build(ApiFunction.Side.SERVER, (call, args) -> body.run((ServerCall) call, args));
    }

    public ApiFunction client(ClientBody body) {
        return build(ApiFunction.Side.CLIENT, (call, args) -> body.run((ClientCall) call, args));
    }

    @SuppressWarnings("unchecked")
    private ApiFunction build(ApiFunction.Side side, ApiFunction.Handler handler) {
        return new ApiFunction(
            null,
            null,
            this.name,
            this.summary,
            side,
            this.kind,
            this.params,
            (Codec<Object>) this.returns,
            this.examples,
            this.notes,
            this.seeAlso,
            handler);
    }
}
