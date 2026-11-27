package com.campusbuddy.service;

import java.util.Map;

public final class PasswordPolicy {
    private PasswordPolicy() { }

    public static int minimum() { return Math.max(8, Integer.getInteger("campus.auth.passwordMinLength", 8)); }
    public static int maximum() { return Math.max(minimum(), Integer.getInteger("campus.auth.passwordMaxLength", 20)); }

    public static void require(String password, String field) {
        if (password == null || password.length() < minimum() || password.length() > maximum()
                || password.chars().noneMatch(Character::isLetter)
                || password.chars().noneMatch(Character::isDigit))
            throw new ValidationException(field, "密码须为 " + minimum() + "–" + maximum() + " 位，且含字母与数字");
    }

    public static Map<String, Object> publicPolicy() {
        return Map.of("minLength", minimum(), "maxLength", maximum());
    }
}
