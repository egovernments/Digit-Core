/**
 * Evaluation of "derived" mappings of a data config, e.g. "{{dueAmount}}-{{paidAmount}}".
 *
 * A derived formula is arithmetic over variables resolved by the direct and external API
 * mappings. Each variable is converted to a number before the formula is computed. A missing
 * value, an empty string and "NA" count as 0; any other value that is not a number fails the
 * request with the name of the variable, so a wrong amount is never printed.
 */

// Plain decimal numbers only: 12, -3.5, .5, 1e3. No hex, no separators, no identifiers.
const NUMERIC = /^[+-]?(?:\d+\.?\d*|\.\d+)(?:[eE][+-]?\d+)?$/;

// {{name}}, {{&name}} and {{{name}}}
const PLACEHOLDER = /\{\{\{\s*([^{}]+?)\s*\}\}\}|\{\{&?\s*([^{}]+?)\s*\}\}/g;

const lookup = (variableTovalueMap, name) => {
  let current = variableTovalueMap;
  for (const part of name.split(".")) {
    if (
      current === undefined ||
      current === null ||
      !Object.prototype.hasOwnProperty.call(Object(current), part)
    ) {
      return undefined;
    }
    current = current[part];
  }
  return current;
};

/**
 * Converts the value of a formula variable to a finite number.
 * A missing value, an empty string and "NA" count as 0, as they did before.
 */
export const toFormulaNumber = (value, variable) => {
  if (value === undefined || value === null) return 0;
  if (typeof value === "number" && Number.isFinite(value)) return value;
  if (typeof value === "string") {
    const text = value.trim();
    if (text === "" || text === "NA") return 0;
    if (NUMERIC.test(text) && Number.isFinite(Number(text))) return Number(text);
  }
  throw new Error(
    `derived mapping: value of variable '${variable}' is not a number`
  );
};

export const renderDerivedFormula = (formula, variableTovalueMap) => {
  const expression = String(formula)
    .replace(/-/g, " - ")
    .replace(/\+/g, " + ")
    .replace(PLACEHOLDER, (match, unescapedName, name) => {
      const variable = (unescapedName || name).trim();
      // sections, partials, comments and delimiter changes are not part of a formula
      if (/^[#^/!>=]/.test(variable)) {
        throw new Error(
          "derived mapping: formula has template syntax other than {{variable}}"
        );
      }
      const number = toFormulaNumber(
        lookup(variableTovalueMap, variable),
        variable
      );
      return number < 0 || Object.is(number, -0) ? `(${number})` : String(number);
    });

  if (expression.includes("{{") || expression.includes("}}")) {
    throw new Error(
      "derived mapping: formula has template syntax other than {{variable}}"
    );
  }
  return expression.replace(/NA/g, "0");
};

export const evaluateDerivedFormula = (formula, variableTovalueMap) => {
  const expression = renderDerivedFormula(formula, variableTovalueMap);
  return Function(`'use strict'; return (${expression})`)();
};
