import { inject, provide } from 'vue'

const pageKeys = new Map()

function pageKey(name) {
  if (!pageKeys.has(name)) pageKeys.set(name, Symbol(name))
  return pageKeys.get(name)
}

export function providePageContext(name, context) {
  provide(pageKey(name), context)
}

export function usePageContext(name) {
  const context = inject(pageKey(name))
  if (!context) throw new Error('Missing page context: ' + name)
  return context
}
