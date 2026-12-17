package com.rollcall.analysis;

import com.rollcall.analysis.FlagEvaluationContext.ReviewerCountSnapshot;
import com.rollcall.analysis.FlagsDtos.FlagItem;
import com.rollcall.analysis.FlagsDtos.FlagRuleType;
import com.rollcall.analysis.FlagsDtos.FlagSeverity;
import com.rollcall.analysis.FlagsDtos.FlagSubject;
import com.rollcall.analysis.FlagsDtos.FlagSubjectType;
import java.util.ArrayList;
import java.util.List;
import org.springframework.stereotype.Component;

@Component
public class ReviewBottleneckRule implements FlagRule {

    @Override
    public FlagRuleType ruleType() {
        return FlagRuleType.REVIEW_BOTTLENECK;
    }

    @Override
    public List<FlagItem> evaluate(FlagEvaluationContext ctx) {
        if (!ctx.pmView()) {
            return List.of();
        }
        int minReviews = ctx.settings().bottleneckMinReviews();
        int sharePercent = ctx.settings().bottleneckSharePercent();
        int total = ctx.windowTotalReviews();
        if (total < minReviews || total == 0) {
            return List.of();
        }

        List<FlagItem> flags = new ArrayList<>();
        for (ReviewerCountSnapshot rc : ctx.windowReviewCounts()) {
            if (rc.reviewCount() * 100L >= (long) total * sharePercent) {
                int actualPct = (int) Math.round((rc.reviewCount() * 100.0) / total);
                flags.add(new FlagItem(
                        ruleType().name(),
                        FlagSeverity.MEDIUM.name(),
                        null,
                        new FlagSubject(FlagSubjectType.CONTRIBUTOR, "contributor:" + rc.githubId(), rc.login()),
                        rc.earliestReviewAt(),
                        rc.login() + " submitted " + actualPct + "% of reviews (" + rc.reviewCount() + "/" + total + ")",
                        null,
                        false
                ));
            }
        }
        return flags;
    }
}
