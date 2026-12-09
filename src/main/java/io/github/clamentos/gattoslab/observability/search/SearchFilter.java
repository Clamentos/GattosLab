package io.github.clamentos.gattoslab.observability.search;

///
import io.github.clamentos.gattoslab.utils.GenericUtils;

///..
import java.util.ArrayList;
import java.util.List;

///..
import lombok.Getter;
import lombok.Setter;

///
@Getter
@Setter

///
public final class SearchFilter {

    ///
    private long startTime;
    private long endTime;
    private long bucketSize;
    private List<String> strings;

    ///
    public SearchFilter() {

        this.startTime = GenericUtils.MIN_ISO_DATE_TIMESTAMP;
        this.endTime = GenericUtils.MAX_ISO_DATE_TIMESTAMP;
        this.bucketSize = 0;
        this.strings = new ArrayList<>(5);
    }

    ///
}
