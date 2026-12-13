import type { MenuItem } from '@/app/menu'

const ISSUE_URL = 'https://github.com/kchmin/OneByOne/issues'

/** 아직 만들지 않은 화면. 그 화면을 만드는 이슈를 알려 준다. */
export function PlaceholderPage({ item }: { item: MenuItem }) {
  return (
    <main className="flex h-full flex-col items-center justify-center gap-3 p-6 text-center">
      <item.icon className="size-8 text-subtle-foreground" />
      <h2>{item.label}</h2>
      <p className="text-muted-foreground">아직 만들지 않은 화면입니다.</p>
      {item.issues && (
        <p className="flex gap-2">
          {item.issues.map((issue) => (
            <a
              key={issue}
              href={`${ISSUE_URL}/${issue}`}
              target="_blank"
              rel="noopener noreferrer"
              className="font-mono text-[13px] text-primary underline-offset-4 hover:underline"
            >
              #{issue}
            </a>
          ))}
        </p>
      )}
    </main>
  )
}
