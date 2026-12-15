package pt.ua.tqs.flexmotion_cycles.boundary;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import pt.ua.tqs.flexmotion_cycles.domain.ReturnCondition;

/** US-18: the vehicle's condition at the return and, for a faulty one, what was found. */
public record HubReturnRequest(@NotNull ReturnCondition condition,
        @Size(max = HubReturnRequest.MAX_NOTE_LENGTH) String note) {

    /**
     * The note ends up in the ticket's description, which holds 255 characters with the
     * booking it comes from.
     */
    public static final int MAX_NOTE_LENGTH = 200;
}