package io.github.clamentos.gattoslab.exceptions;

///
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Getter;

///
@AllArgsConstructor(access = AccessLevel.PRIVATE)
@Getter

///
public enum Failure {

    ///
    BAD_HEADER_LINE,
    BAD_FIRST_LINE,
    BAD_PROTOCOL,
    CHART_TOO_BIG,
    CHUNK_TOO_BIG,
    MALFORMED_CHUNK_SIZE,
    MALFORMED_OR_MISSING_FILTER_HEADER,
    PROTOCOL_CHANGE_NOT_SUPPORTED,
    TRANSFER_TOO_BIG;

    ///
}
