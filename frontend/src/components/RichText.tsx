import { Placeholder } from '@tiptap/extensions'
import { BackgroundColor, Color, TextStyle } from '@tiptap/extension-text-style'
import { EditorContent, useEditor, type Editor } from '@tiptap/react'
import { StarterKit } from '@tiptap/starter-kit'
import { useEffect, useRef } from 'react'
import { MARK_COLOR, RED_COLOR, toHtml } from '@/lib/richtext'
import { cn } from '@/lib/utils'

type Tool = {
  key: string
  label: string
  title: string
  className?: string
  run: (editor: Editor) => void
}

/** 도구 줄. 구성과 이름은 기존 앱과 같다. */
const TOOLS: Tool[] = [
  { key: 'bold', label: '가', title: '굵게 (Ctrl+B)', className: 'font-bold', run: (e) => e.chain().focus().toggleBold().run() },
  { key: 'italic', label: '가', title: '기울임 (Ctrl+I)', className: 'italic', run: (e) => e.chain().focus().toggleItalic().run() },
  { key: 'underline', label: '가', title: '밑줄 (Ctrl+U)', className: 'underline', run: (e) => e.chain().focus().toggleUnderline().run() },
  { key: 'strike', label: '가', title: '취소선', className: 'line-through', run: (e) => e.chain().focus().toggleStrike().run() },
  { key: 'mark', label: '가', title: '형광펜', className: 'rich-tool-mark', run: (e) => e.chain().focus().setBackgroundColor(MARK_COLOR).run() },
  { key: 'red', label: '가', title: '빨간 글자', className: 'rich-tool-red', run: (e) => e.chain().focus().setColor(RED_COLOR).run() },
  { key: 'bullet', label: '• 목록', title: '글머리 기호 목록', run: (e) => e.chain().focus().toggleBulletList().run() },
  { key: 'ordered', label: '1. 목록', title: '번호 목록', run: (e) => e.chain().focus().toggleOrderedList().run() },
  {
    key: 'clear',
    label: '지우기',
    title: '선택한 글의 서식 지우기',
    run: (e) => e.chain().focus().unsetAllMarks().run()
  }
]

type Props = {
  value: string
  onChange: (html: string) => void
  onBlur?: () => void
  placeholder?: string
  /** 화면 낭독기에 알려 줄 이름 */
  label: string
  className?: string
  /** 나타나자마자 글을 쓸 수 있게 커서를 둔다. */
  autoFocus?: boolean
}

/** 굵게·밑줄·형광펜·목록 등을 쓸 수 있는 글 입력란 */
export function RichText({ value, onChange, onBlur, placeholder, label, className, autoFocus = false }: Props) {
  /** 이 입력란이 마지막으로 알린 값. 바깥에서 값이 바뀐 것인지 가려내는 데 쓴다. */
  const last = useRef(value)
  const handlers = useRef({ onChange, onBlur })
  useEffect(() => {
    handlers.current = { onChange, onBlur }
  })

  const editor = useEditor({
    extensions: [
      StarterKit.configure({
        heading: false,
        blockquote: false,
        code: false,
        codeBlock: false,
        horizontalRule: false,
        link: false
      }),
      TextStyle,
      Color,
      BackgroundColor,
      Placeholder.configure({ placeholder: placeholder ?? '' })
    ],
    content: toHtml(value),
    autofocus: autoFocus ? 'end' : false,
    editorProps: {
      attributes: { class: 'rich-body', role: 'textbox', 'aria-multiline': 'true', 'aria-label': label },
      // 다른 곳의 서식이 딸려 오지 않도록 글자만 붙여 넣는다.
      handlePaste: (view, event) => {
        const text = event.clipboardData?.getData('text/plain')
        if (!text) return false
        return view.pasteText(text)
      }
    },
    onUpdate: ({ editor: current }) => {
      // 글자가 없으면 빈 값으로 저장한다.
      const html = current.isEmpty ? '' : current.getHTML()
      last.current = html
      handlers.current.onChange(html)
    },
    onBlur: () => handlers.current.onBlur?.()
  })

  // 바깥에서 값이 바뀐 경우에만 내용을 다시 넣는다. (입력 중에는 커서가 튀지 않게 그대로 둔다)
  useEffect(() => {
    if (!editor || value === last.current || editor.isFocused) return
    last.current = value
    editor.commands.setContent(toHtml(value), { emitUpdate: false })
  }, [editor, value])

  return (
    <div className={cn('rounded-md border border-input bg-transparent focus-within:border-ring', className)}>
      <div className="flex flex-wrap gap-1 border-b p-1" role="toolbar" aria-label="글 서식">
        {TOOLS.map((tool) => (
          <button
            key={tool.key}
            type="button"
            title={tool.title}
            aria-label={tool.title}
            className={cn(
              'h-7 min-w-7 rounded-sm px-2 text-[13px] text-muted-foreground hover:bg-accent hover:text-foreground',
              tool.className
            )}
            // 버튼을 눌러도 글의 선택 영역이 풀리지 않게 한다.
            onMouseDown={(event) => event.preventDefault()}
            onClick={() => editor && tool.run(editor)}
          >
            {tool.label}
          </button>
        ))}
      </div>
      <EditorContent editor={editor} />
    </div>
  )
}
