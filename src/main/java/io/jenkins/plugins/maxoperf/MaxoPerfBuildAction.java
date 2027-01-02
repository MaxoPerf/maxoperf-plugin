package io.jenkins.plugins.maxoperf;

import hudson.model.Run;
import java.io.IOException;
import java.io.Serializable;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import jenkins.model.RunAction2;

/** The build page panel: one row per test, accumulated over every {@code run} of the build. */
public final class MaxoPerfBuildAction implements RunAction2 {
    // CopyOnWriteArrayList: parallel stages append while the build record is being saved.
    private final List<Row> rows = new CopyOnWriteArrayList<>();
    private transient Run<?, ?> run;

    static void record(Run<?, ?> run, Map<String, Object> result) throws IOException {
        MaxoPerfBuildAction action;
        synchronized (MaxoPerfBuildAction.class) {
            action = run.getAction(MaxoPerfBuildAction.class);
            if (action == null) {
                action = new MaxoPerfBuildAction();
                run.addAction(action);
            }
        }
        if (result.get("results") instanceof List<?> results) {
            for (Object item : results) {
                if (item instanceof Map<?, ?> test) {
                    action.rows.add(new Row(test));
                }
            }
        }
        run.save();
    }

    public List<Row> getRows() {
        return rows;
    }

    public boolean hasCriteria() {
        return rows.stream().anyMatch(row -> !row.criteria.isEmpty());
    }

    /** The build whose tabs and side panel {@code l:run-subpage} shows around the results. */
    public Run<?, ?> getObject() {
        return run;
    }

    @Override
    public void onAttached(Run<?, ?> r) {
        run = r;
    }

    @Override
    public void onLoad(Run<?, ?> r) {
        run = r;
    }

    @Override
    public String getIconFileName() {
        return "symbol-stats-chart-outline plugin-ionicons-api";
    }

    @Override
    public String getDisplayName() {
        return "MaxoPerf results";
    }

    @Override
    public String getUrlName() {
        return "maxoperf";
    }

    private static String text(Object value) {
        return value == null ? "" : String.valueOf(value);
    }

    public static final class Row implements Serializable {
        private static final long serialVersionUID = 1L;

        private final String name;
        private final String verdict;
        private final String error;
        private final String reportUrl;
        private final ArrayList<Criterion> criteria = new ArrayList<>();

        Row(Map<?, ?> test) {
            name = text(test.get("name") != null ? test.get("name") : test.get("file"));
            String status = text(test.get("status"));
            verdict = Boolean.TRUE.equals(test.get("passed")) ? "passed" : status.isEmpty() ? "not run" : status;
            error = text(test.get("error"));
            reportUrl = text(test.get("reportUrl"));
            if (test.get("criteria") instanceof List<?> list) {
                for (Object item : list) {
                    if (item instanceof Map<?, ?> criterion) {
                        criteria.add(new Criterion(criterion));
                    }
                }
            }
        }

        public String getName() {
            return name;
        }

        public String getVerdict() {
            return verdict;
        }

        public String getError() {
            return error;
        }

        public String getReportUrl() {
            return reportUrl;
        }

        /** Only http(s) is ever rendered as a link. */
        public String getLink() {
            return reportUrl.matches("(?i)https?://.*") ? reportUrl : null;
        }

        public List<Criterion> getCriteria() {
            return criteria;
        }
    }

    public static final class Criterion implements Serializable {
        private static final long serialVersionUID = 1L;

        private final String label;
        private final String status;
        private final String observed;
        private final String threshold;

        Criterion(Map<?, ?> criterion) {
            label = text(criterion.get("label"));
            status = text(criterion.get("status"));
            observed = text(criterion.get("observedValue"));
            threshold = text(criterion.get("threshold"));
        }

        public String getLabel() {
            return label;
        }

        public String getStatus() {
            return status;
        }

        public String getObserved() {
            return observed;
        }

        public String getThreshold() {
            return threshold;
        }
    }
}
