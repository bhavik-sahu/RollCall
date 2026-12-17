package com.rollcall.analysis;

import com.rollcall.analysis.FlagsDtos.FlagItem;
import com.rollcall.analysis.FlagsDtos.FlagRuleType;
import java.util.List;

public interface FlagRule {

    FlagRuleType ruleType();

    List<FlagItem> evaluate(FlagEvaluationContext context);
}
