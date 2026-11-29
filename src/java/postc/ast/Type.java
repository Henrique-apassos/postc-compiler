package postc.ast;

public record Type(BaseType base, int dimensions) {
    public enum BaseType {
        INT, FLOAT, CHAR, STRING, BOOL, VOID;

        public static BaseType fromString(String text) {
            return switch (text) {
                case "int" -> INT;
                case "float" -> FLOAT;
                case "char" -> CHAR;
                case "string" -> STRING;
                case "bool" -> BOOL;
                case "void" -> VOID;
                default -> throw new IllegalArgumentException("Tipo desconhecido: " + text);
            };
        }
    }

    public boolean isArray() {
        return dimensions > 0;
    }
}