package com.liansishen.numen.api.seat;

import java.util.UUID;

import com.liansishen.numen.api.social.Reason;
import com.liansishen.numen.mcp.rpc.RpcException;

final class SeatErrors {

    static final int NOT_YOURS = -32001;
    static final int NO_SEAT = -32002;
    static final int STALE_GENERATION = -32003;
    static final int REFUSED = -32004;

    static final String DISPLACED = "displaced";
    static final String WRITE_FAILED = "write_failed";

    private SeatErrors() {}

    static RpcException notYours(UUID companion) {
        return new RpcException(
            NOT_YOURS,
            "companion " + companion + " does not exist or was not created by you; "
                + "only her creator's connection may open her seat");
    }

    static RpcException noSeat(UUID companion) {
        return new RpcException(
            NO_SEAT,
            "the seat of companion " + companion + " is not open on this connection; "
                + "send " + SeatMethods.SEAT_OPEN + " first");
    }

    static RpcException refused(Reason reason) {
        return new RpcException(REFUSED, reason.name());
    }

    static RpcException staleGeneration(long believed, long actual) {
        return new RpcException(
            STALE_GENERATION,
            "her body is at generation " + actual + ", not " + believed
                + ": she entered the world again since you last heard from her, so this is not the body you meant");
    }
}
