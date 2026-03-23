#!/bin/bash
# Syntax verification for Kotlin files
# This checks basic syntax without requiring full Gradle/Android SDK

echo "=== Kotlin Syntax Verification ==="
echo ""

ERRORS=0
FILES_CHECKED=0

# Check each Kotlin file for common syntax errors
for file in $(find app/src/main/java app/src/test/java -name "*.kt" 2>/dev/null); do
    FILES_CHECKED=$((FILES_CHECKED + 1))
    FILENAME=$(basename "$file")

    # Check for balanced braces
    OPEN_BRACES=$(grep -o '{' "$file" | wc -l)
    CLOSE_BRACES=$(grep -o '}' "$file" | wc -l)

    # Check for balanced parentheses
    OPEN_PARENS=$(grep -o '(' "$file" | wc -l)
    CLOSE_PARENS=$(grep -o ')' "$file" | wc -l)

    # Check for package declaration
    HAS_PACKAGE=$(grep -c "^package " "$file" || echo "0")

    # Check for basic structure
    if [ "$OPEN_BRACES" -ne "$CLOSE_BRACES" ]; then
        echo "  ✗ $FILENAME - Unbalanced braces ($OPEN_BRACES open, $CLOSE_BRACES close)"
        ERRORS=$((ERRORS + 1))
    elif [ "$OPEN_PARENS" -ne "$CLOSE_PARENS" ]; then
        echo "  ✗ $FILENAME - Unbalanced parentheses"
        ERRORS=$((ERRORS + 1))
    elif [ "$HAS_PACKAGE" -eq 0 ]; then
        echo "  ✗ $FILENAME - Missing package declaration"
        ERRORS=$((ERRORS + 1))
    else
        echo "  ✓ $FILENAME - Syntax OK"
    fi
done

echo ""
echo "=== Summary ==="
echo "Files checked: $FILES_CHECKED"
echo "Errors found: $ERRORS"

if [ $ERRORS -eq 0 ]; then
    echo "Result: PASS - All files have valid basic syntax"
    exit 0
else
    echo "Result: FAIL - $ERRORS files have syntax issues"
    exit 1
fi
