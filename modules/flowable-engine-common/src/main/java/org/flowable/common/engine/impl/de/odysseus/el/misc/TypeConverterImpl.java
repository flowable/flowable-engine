/*
 * Copyright 2006-2009 Odysseus Software GmbH
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package org.flowable.common.engine.impl.de.odysseus.el.misc;

import java.beans.PropertyEditor;
import java.beans.PropertyEditorManager;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.lang.reflect.Proxy;
import java.math.BigDecimal;
import java.math.BigInteger;
import java.util.function.Supplier;

import org.flowable.common.engine.impl.javax.el.ELCoercionException;
import org.flowable.common.engine.impl.javax.el.ELException;
import org.flowable.common.engine.impl.javax.el.LambdaExpression;

/**
 * Type Conversions as described in EL 2.1 specification (section 1.17).
 */
public class TypeConverterImpl implements TypeConverter {
	private static final long serialVersionUID = 1L;

	protected Boolean coerceToBoolean(Object value) {
		if (value == null || "".equals(value)) {
			return Boolean.FALSE;
		}
		if (value instanceof Boolean) {
			return (Boolean)value;
		}
		if (value instanceof String) {
			return Boolean.valueOf((String)value);
		}
        if (value instanceof LambdaExpression lambdaExpression) {
            return coerceToBoolean(resolveLambdaExpression(lambdaExpression));
        }
		throw new ELCoercionException(LocalMessages.get("error.coerce.type", value, value.getClass(), Boolean.class), value.getClass(), Boolean.class, null);
	}

	protected Character coerceToCharacter(Object value) {
		if (value == null || "".equals(value)) {
			return Character.valueOf((char)0);
		}
		if (value instanceof Character) {
			return (Character)value;
		}
		if (value instanceof Number) {
			return Character.valueOf((char)((Number)value).shortValue());
		}
		if (value instanceof String) {
			return Character.valueOf(((String)value).charAt(0));
		}
        if (value instanceof LambdaExpression lambdaExpression) {
            return coerceToCharacter(resolveLambdaExpression(lambdaExpression));
        }
		throw new ELCoercionException(LocalMessages.get("error.coerce.type", value, value.getClass(), Character.class), value.getClass(), Character.class, null);
	}

	protected BigDecimal coerceToBigDecimal(Object value) {
		if (value == null || "".equals(value)) {
			return BigDecimal.valueOf(0L);
		}
		if (value instanceof BigDecimal) {
			return (BigDecimal)value;
		}
		if (value instanceof BigInteger) {
			return new BigDecimal((BigInteger)value);
		}
		if (value instanceof Number) {
			return new BigDecimal(((Number)value).doubleValue());
		}
		if (value instanceof String) {
			try {
				return new BigDecimal((String)value);
			} catch (NumberFormatException e) {
				throw new ELCoercionException(LocalMessages.get("error.coerce.value", value, value.getClass(), BigDecimal.class), value.getClass(), BigDecimal.class, e);
			}
		}
		if (value instanceof Character) {
			return new BigDecimal((short)((Character)value).charValue());
		}
        if (value instanceof LambdaExpression lambdaExpression) {
            return coerceToBigDecimal(resolveLambdaExpression(lambdaExpression));
        }
		throw new ELCoercionException(LocalMessages.get("error.coerce.type", value, value.getClass(), BigDecimal.class), value.getClass(), BigDecimal.class, null);
	}

	protected BigInteger coerceToBigInteger(Object value) {
		if (value == null || "".equals(value)) {
			return BigInteger.valueOf(0L);
		}
		if (value instanceof BigInteger) {
			return (BigInteger)value;
		}
		if (value instanceof BigDecimal) {
			return ((BigDecimal)value).toBigInteger();
		}
		if (value instanceof Number) {
			return BigInteger.valueOf(((Number)value).longValue());
		}
		if (value instanceof String) {
			try {
				return new BigInteger((String)value);
			} catch (NumberFormatException e) {
				throw new ELCoercionException(LocalMessages.get("error.coerce.value", value, value.getClass(), BigInteger.class), value.getClass(), BigInteger.class, e);
			}
		}
		if (value instanceof Character) {
			return BigInteger.valueOf((short)((Character)value).charValue());
		}
        if (value instanceof LambdaExpression lambdaExpression) {
            return coerceToBigInteger(resolveLambdaExpression(lambdaExpression));
        }
		throw new ELCoercionException(LocalMessages.get("error.coerce.type", value, value.getClass(), BigInteger.class), value.getClass(), BigInteger.class, null);
	}

	protected Double coerceToDouble(Object value) {
		if (value == null || "".equals(value)) {
			return Double.valueOf(0);
		}
		if (value instanceof Double) {
			return (Double)value;
		}
		if (value instanceof Number) {
			return Double.valueOf(((Number)value).doubleValue());
		}
		if (value instanceof String) {
			try {
				return Double.valueOf((String)value);
			} catch (NumberFormatException e) {
				throw new ELCoercionException(LocalMessages.get("error.coerce.value", value, value.getClass(), Double.class), value.getClass(), Double.class, e);
			}
		}
		if (value instanceof Character) {
			return Double.valueOf((short)((Character)value).charValue());
		}
        if (value instanceof LambdaExpression lambdaExpression) {
            return coerceToDouble(resolveLambdaExpression(lambdaExpression));
        }
		throw new ELCoercionException(LocalMessages.get("error.coerce.type", value, value.getClass(), Double.class), value.getClass(), Double.class, null);
	}

	protected Float coerceToFloat(Object value) {
		if (value == null || "".equals(value)) {
			return Float.valueOf(0);
		}
		if (value instanceof Float) {
			return (Float)value;
		}
		if (value instanceof Number) {
			return Float.valueOf(((Number)value).floatValue());
		}
		if (value instanceof String) {
			try {
				return Float.valueOf((String)value);
			} catch (NumberFormatException e) {
				throw new ELCoercionException(LocalMessages.get("error.coerce.value", value, value.getClass(), Float.class), value.getClass(), Float.class, e);
			}
		}
		if (value instanceof Character) {
			return Float.valueOf((short)((Character)value).charValue());
		}
        if (value instanceof LambdaExpression lambdaExpression) {
            return coerceToFloat(resolveLambdaExpression(lambdaExpression));
        }
		throw new ELCoercionException(LocalMessages.get("error.coerce.type", value, value.getClass(), Float.class), value.getClass(), Float.class, null);
	}

	protected Long coerceToLong(Object value) {
		if (value == null || "".equals(value)) {
			return Long.valueOf(0L);
		}
		if (value instanceof Long) {
			return (Long)value;
		}
		if (value instanceof Number) {
			return Long.valueOf(((Number)value).longValue());
		}
		if (value instanceof String) {
			try {
				return Long.valueOf((String)value);
			} catch (NumberFormatException e) {
				throw new ELCoercionException(LocalMessages.get("error.coerce.value", value, value.getClass(), Long.class), value.getClass(), Long.class, e);
			}
		}
		if (value instanceof Character) {
			return Long.valueOf((short)((Character)value).charValue());
		}
        if (value instanceof LambdaExpression lambdaExpression) {
            return coerceToLong(resolveLambdaExpression(lambdaExpression));
        }
		throw new ELCoercionException(LocalMessages.get("error.coerce.type", value, value.getClass(), Long.class), value.getClass(), Long.class, null);
	}

	protected Integer coerceToInteger(Object value) {
		if (value == null || "".equals(value)) {
			return Integer.valueOf(0);
		}
		if (value instanceof Integer) {
			return (Integer)value;
		}
		if (value instanceof Number) {
			return Integer.valueOf(((Number)value).intValue());
		}
		if (value instanceof String) {
			try {
				return Integer.valueOf((String)value);
			} catch (NumberFormatException e) {
				throw new ELCoercionException(LocalMessages.get("error.coerce.value", value, value.getClass(), Integer.class), value.getClass(), Integer.class, e);
			}
		}
		if (value instanceof Character) {
			return Integer.valueOf((short)((Character)value).charValue());
		}
        if (value instanceof LambdaExpression lambdaExpression) {
            return coerceToInteger(resolveLambdaExpression(lambdaExpression));
        }
		throw new ELCoercionException(LocalMessages.get("error.coerce.type", value, value.getClass(), Integer.class), value.getClass(), Integer.class, null);
	}

	protected Short coerceToShort(Object value) {
		if (value == null || "".equals(value)) {
			return Short.valueOf((short)0);
		}
		if (value instanceof Short) {
			return (Short)value;
		}
		if (value instanceof Number) {
			return Short.valueOf(((Number)value).shortValue());
		}
		if (value instanceof String) {
			try {
				return Short.valueOf((String)value);
			} catch (NumberFormatException e) {
				throw new ELCoercionException(LocalMessages.get("error.coerce.value", value, value.getClass(), Short.class), value.getClass(), Short.class, e);
			}
		}
		if (value instanceof Character) {
			return Short.valueOf((short)((Character)value).charValue());
		}
        if (value instanceof LambdaExpression lambdaExpression) {
            return coerceToShort(resolveLambdaExpression(lambdaExpression));
        }
		throw new ELCoercionException(LocalMessages.get("error.coerce.type", value, value.getClass(), Short.class), value.getClass(), Short.class, null);
	}

	protected Byte coerceToByte(Object value) {
		if (value == null || "".equals(value)) {
			return Byte.valueOf((byte)0);
		}
		if (value instanceof Byte) {
			return (Byte)value;
		}
		if (value instanceof Number) {
			return Byte.valueOf(((Number)value).byteValue());
		}
		if (value instanceof String) {
			try {
				return Byte.valueOf((String)value);
			} catch (NumberFormatException e) {
				throw new ELCoercionException(LocalMessages.get("error.coerce.value", value, value.getClass(), Byte.class), value.getClass(), Byte.class, e);
			}
		}
		if (value instanceof Character) {
			return Byte.valueOf(Short.valueOf((short)((Character)value).charValue()).byteValue());
		}
        if (value instanceof LambdaExpression lambdaExpression) {
            return coerceToByte(resolveLambdaExpression(lambdaExpression));
        }
		throw new ELCoercionException(LocalMessages.get("error.coerce.type", value, value.getClass(), Byte.class), value.getClass(), Byte.class, null);
	}

	protected String coerceToString(Object value) {
		if (value == null) {
			return "";
		}
		if (value instanceof String) {
			return (String)value;
		}
		if (value instanceof Enum<?>) {
			return ((Enum<?>)value).name();
		}
        if (value instanceof LambdaExpression lambdaExpression) {
            return coerceToString(resolveLambdaExpression(lambdaExpression));
        }
		return value.toString();
	}

    protected Object resolveLambdaExpression(LambdaExpression lambdaExpression) {
        Object value = lambdaExpression;
        while (value instanceof LambdaExpression expression && expression.getFormalParameters().isEmpty()) {
            value = expression.invoke();
        }
        return value;
    }

	@SuppressWarnings("unchecked")
	protected <T extends Enum<T>> T coerceToEnum(Object value, Class<T> type) {
		if (value == null || "".equals(value)) {
			return null;
		}
		if (type.isInstance(value)) {
			return (T)value;
		}
		if (value instanceof String) {
			try {
				return Enum.valueOf(type, (String)value);
			} catch (IllegalArgumentException e) {
				throw new ELCoercionException(LocalMessages.get("error.coerce.value", value, value.getClass(), type), value.getClass(), type, e);
			}
		}
        if (value instanceof LambdaExpression lambdaExpression) {
            return coerceToEnum(resolveLambdaExpression(lambdaExpression), type);
        }
		throw new ELCoercionException(LocalMessages.get("error.coerce.type", value, value.getClass(), type), value.getClass(), type, null);
	}

	protected Object coerceStringToType(String value, Class<?> type) {
		PropertyEditor editor = PropertyEditorManager.findEditor(type);
		if (editor == null) {
			if ("".equals(value)) {
				return null;
			}
			throw new ELCoercionException(LocalMessages.get("error.coerce.type", value, String.class, type), String.class, type, null);
		} else {
			if ("".equals(value)) {
				try {
					editor.setAsText(value);
				} catch (IllegalArgumentException e) {
					return null;
				}
			} else {
				try {
					editor.setAsText(value);
				} catch (IllegalArgumentException e) {
					throw new ELCoercionException(LocalMessages.get("error.coerce.value", value, value.getClass(), type), value.getClass(), type, e);
				}
			}
			return editor.getValue();
		}
	}

	protected <T> T coerceToFunctionalInterface(LambdaExpression lambdaExpression, Class<T> type) {
		Supplier<T> proxy = () -> {
			// Create a dynamic proxy for the functional interface
			@SuppressWarnings("unchecked")
			T result = (T) Proxy.newProxyInstance(type.getClassLoader(), new Class[] { type },
					(Object obj, Method method, Object[] args) -> {
						// Functional interfaces have a single, abstract method
						if (!Modifier.isAbstract(method.getModifiers())) {
							throw new ELException(LocalMessages.get("error.coerce.nonAbstract", type, method));
						}
						return lambdaExpression.invoke(args);
					});
			return result;
		};
		return proxy.get();
	}

    protected Object coerceToPrimitive(Object value, Class<?> type) {
        if (type == long.class) {
            return coerceToLong(value);
        }
        if (type == double.class) {
            return coerceToDouble(value);
        }
        if (type == boolean.class) {
            return coerceToBoolean(value);
        }
        if (type == int.class) {
            return coerceToInteger(value);
        }
        if (type == float.class) {
            return coerceToFloat(value);
        }
        if (type == short.class) {
            return coerceToShort(value);
        }
        if (type == byte.class) {
            return coerceToByte(value);
        }
        if (type == char.class) {
            return coerceToCharacter(value);
        }

        throw new ELCoercionException(LocalMessages.get("error.coerce.type", value, value.getClass(), type), value.getClass(), type, null);
    }

	@SuppressWarnings("unchecked")
	protected Object coerceToType(Object value, Class<?> type) {
		if (type == String.class) {
			return coerceToString(value);
		}
        if (type.isPrimitive()) {
            return coerceToPrimitive(value, type);
        }
		if (value == null) {
			return null;
		}
		if (type == Long.class) {
			return coerceToLong(value);
		}
		if (type == Double.class) {
			return coerceToDouble(value);
		}
		if (type == Boolean.class) {
			return coerceToBoolean(value);
		}
		if (type == Integer.class) {
			return coerceToInteger(value);
		}
		if (type == Float.class) {
			return coerceToFloat(value);
		}
		if (type == Short.class) {
			return coerceToShort(value);
		}
		if (type == Byte.class) {
			return coerceToByte(value);
		}
		if (type == Character.class) {
			return coerceToCharacter(value);
		}
		if (type == BigDecimal.class) {
			return coerceToBigDecimal(value);
		}
		if (type == BigInteger.class) {
			return coerceToBigInteger(value);
		}
		if (type.getSuperclass() == Enum.class) {
			return coerceToEnum(value, (Class<? extends Enum>)type);
		}
        if (value instanceof LambdaExpression lambdaExpression) {
            if (LambdaExpression.class == type) {
                return lambdaExpression;
            }

            if (isFunctionalInterface(type)) {
                return coerceToFunctionalInterface(lambdaExpression, (Class<?>) type);
            }

            value = resolveLambdaExpression(lambdaExpression);
        }
		if (value == null || value.getClass() == type || type.isInstance(value)) {
			return value;
		}

		if (value instanceof String) {
			return coerceStringToType((String)value, type);
		}
		throw new ELCoercionException(LocalMessages.get("error.coerce.type", value, value.getClass(), type), value.getClass(), type, null);
	}
	
	@Override
	public boolean equals(Object obj) {
		return obj != null && obj.getClass().equals(getClass());
	}

	@Override
	public int hashCode() {
		return getClass().hashCode();
	}

	@SuppressWarnings("unchecked")
    @Override
	public <T> T convert(Object value, Class<T> type) throws ELException {
		return (T)coerceToType(value, type);
	}

	// Copied from Tomcat org.apache.el.lang.ELSupport
	static boolean isFunctionalInterface(Class<?> type) {

		if (!type.isInterface()) {
			return false;
		}

		boolean foundAbstractMethod = false;
		Method[] methods = type.getMethods();
		for (Method method : methods) {
			if (Modifier.isAbstract(method.getModifiers())) {
				// Abstract methods that override one of the public methods
				// of Object don't count
				if (overridesObjectMethod(method)) {
					continue;
				}
				if (foundAbstractMethod) {
					// Found more than one
					return false;
				} else {
					foundAbstractMethod = true;
				}
			}
		}
		return foundAbstractMethod;
	}

	// Copied from Tomcat org.apache.el.lang.ELSupport
	private static boolean overridesObjectMethod(Method method) {
		// There are three methods that can be overridden
		if ("equals".equals(method.getName())) {
			if (method.getReturnType().equals(boolean.class)) {
				if (method.getParameterCount() == 1) {
					return method.getParameterTypes()[0].equals(Object.class);
				}
			}
		} else if ("hashCode".equals(method.getName())) {
			if (method.getReturnType().equals(int.class)) {
				return method.getParameterCount() == 0;
			}
		} else if ("toString".equals(method.getName())) {
			if (method.getReturnType().equals(String.class)) {
				return method.getParameterCount() == 0;
			}
		}

		return false;
	}
}
