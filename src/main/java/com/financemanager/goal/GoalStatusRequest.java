package com.financemanager.goal;

import jakarta.validation.constraints.NotNull;

public record GoalStatusRequest(@NotNull(message = "Status is required") GoalStatus status) {
}
