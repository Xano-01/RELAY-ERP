import type { MdmCategory, MdmCategoryMember } from '@/api/mdm'

export interface CategoryNode {
  id: string
  label: string
  code: string
  enabled: boolean
  kind: 'root' | 'category' | 'member'
  children: CategoryNode[]
}

export function buildCategoryTree(categories: MdmCategory[], members: MdmCategoryMember[] = []) {
  const nodes = new Map<string, CategoryNode>()
  for (const category of categories) {
    nodes.set(category.id, {
      id: category.id,
      label: category.name,
      code: category.code,
      enabled: category.enabled,
      kind: 'category',
      children: [],
    })
  }
  const roots: CategoryNode[] = []
  for (const category of categories) {
    const node = nodes.get(category.id)!
    const parent = category.parentId ? nodes.get(category.parentId) : undefined
    if (parent) parent.children.push(node)
    else roots.push(node)
  }
  for (const member of members) {
    nodes.get(member.categoryId)?.children.push({
      id: `member:${member.id}`,
      label: member.name,
      code: member.code,
      enabled: member.enabled,
      kind: 'member',
      children: [],
    })
  }
  return roots
}
