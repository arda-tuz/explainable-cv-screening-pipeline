import { MantineProvider } from '@mantine/core';
import { createContext, type ReactNode, useCallback, useContext, useMemo, useState } from 'react';
import { flushSync } from 'react-dom';
import { withViewTransition } from '@/app/motion';
import { cssVariablesResolvers } from './cssVariables';
import { themes } from './theme';
import { markDocument, readThemeName, type ThemeName, writeThemeName } from './themes';

interface ThemeChoice {
  name: ThemeName;
  choose(name: ThemeName): void;
}

const Context = createContext<ThemeChoice | null>(null);

/** MantineProvider with the theme the viewer chose (16.13); always the light colour scheme. */
export function ThemeChoiceProvider({ children }: { children: ReactNode }) {
  const [name, setName] = useState<ThemeName>(readThemeName);
  const choose = useCallback((next: ThemeName) => {
    writeThemeName(next);
    // one step for the attribute and the Mantine theme, so a view transition shows the old look and the new one
    withViewTransition(() => {
      markDocument(next);
      flushSync(() => setName(next));
    });
  }, []);
  const value = useMemo(() => ({ name, choose }), [name, choose]);
  return (
    <Context.Provider value={value}>
      <MantineProvider
        theme={themes[name]}
        cssVariablesResolver={cssVariablesResolvers[name]}
        forceColorScheme="light"
      >
        {children}
      </MantineProvider>
    </Context.Provider>
  );
}

export function useThemeChoice(): ThemeChoice {
  const choice = useContext(Context);
  if (choice === null) throw new Error('useThemeChoice outside ThemeChoiceProvider');
  return choice;
}
