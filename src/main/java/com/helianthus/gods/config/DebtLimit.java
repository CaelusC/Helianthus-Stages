package com.helianthus.gods.config;

import java.util.List;

/**
 * How much debt a god accepts, and for how long. Above the cap or after repaymentHours the penalty hits every repeatHours,
 * multiplied by the step, which rises by one each time up to maxStep. From lockoutStep on the god offers no deals; 0 never does.
 * The max health part of the penalty lasts for repeatHours.
 */
public record DebtLimit(Integer cap, Integer repaymentHours, Integer interestPercent, Integer repeatHours, Integer maxStep, Integer lockoutStep,
                        List<Effect> penalty)
{
    public DebtLimit
    {
        cap = cap == null ? 0 : cap;
        repaymentHours = repaymentHours == null ? 168 : repaymentHours;
        interestPercent = interestPercent == null ? 10 : interestPercent;
        repeatHours = repeatHours == null ? 24 : repeatHours;
        maxStep = maxStep == null ? 3 : maxStep;
        lockoutStep = lockoutStep == null ? 2 : lockoutStep;
        penalty = penalty == null ? List.of() : List.copyOf(penalty);
    }

    public long repaymentMs()
    {
        return repaymentHours * 3_600_000L;
    }

    public long repeatMs()
    {
        return repeatHours * 3_600_000L;
    }
}
