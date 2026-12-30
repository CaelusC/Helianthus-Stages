package com.helianthus.core.config;

// A config value that parsed but is not acceptable, with the JSON path of the offending field
public final class InvalidConfigException extends Exception
{
    private final String path;

    public InvalidConfigException(String path, String message)
    {
        super(message);
        this.path = path;
    }

    public String path()
    {
        return path;
    }

    public static void require(boolean condition, String path, String message) throws InvalidConfigException
    {
        if (!condition)
            throw new InvalidConfigException(path, message);
    }

    public static void requireText(String value, String path) throws InvalidConfigException
    {
        require(value != null && !value.isBlank(), path, "is required");
    }
}
