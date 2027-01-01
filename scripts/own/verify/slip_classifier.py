#!/usr/bin/env python3
'''Bounded symbolic UTF-16 single deletion/mismatch classifier equivalence.
The real enum is also paired on exhaustive and Unicode synthetic strings.
No code-unit alphabet restriction is needed: symbolic integers represent
arbitrary units and only equality is inspected. Bounded lengths are not a
universal proof of Kotlin normalization or arbitrary-length strings.'''
from subprocess import run

def conj(items):
    v = list(items)
    return 'true' if not v else '(and ' + ' '.join(v) + ')'
def disj(items):
    v = list(items)
    return 'false' if not v else '(or ' + ' '.join(v) + ')'
def same(i,j): return f'(= a{i} b{j})'
def neq(i,j): return f'(not {same(i,j)})'
lines=['(set-logic QF_LIA)']
for i in range(13): lines += [f'(declare-const a{i} Int)',f'(declare-const b{i} Int)']
# a is the longer row; b has n UTF-16 units. Old tries every omission.
# New matches the first mismatch, skips one long unit, then compares suffix.
for n in range(0,13):
    old=disj(conj(same(i if i<k else i+1,i) for i in range(n)) for k in range(n+1))
    new=disj(conj(list(same(i,i) for i in range(k)) +
                    ([neq(k,k)] if k<n else []) +
                    list(same(i+1,i) for i in range(k,n))) for k in range(n+1))
    lines += ['(push)',f'(assert (distinct {old} {new}))','(check-sat)','(pop)']
# Equal-length classifier's first two mismatches. Early return on third is
# the old list-count classification; exact adjacency and reversed units.
for n in range(1,13):
    count='(+ 0 ' + ' '.join(f'(ite {neq(i,i)} 1 0)' for i in range(n)) + ')'
    old_wrong=f'(= {count} 1)'
    new_wrong=disj(conj([neq(k,k)]+[same(i,i) for i in range(n) if i!=k]) for k in range(n))
    adjacent=disj(conj([neq(k,k),neq(k+1,k+1),same(k,k+1),same(k+1,k)]) for k in range(n-1))
    old_swap=conj([f'(= {count} 2)',adjacent])
    new_swap=disj(conj([neq(k,k),neq(k+1,k+1),same(k,k+1),same(k+1,k)]+[same(i,i) for i in range(n) if i not in (k,k+1)]) for k in range(n-1))
    lines += ['(push)',f'(assert (or (distinct {old_wrong} {new_wrong}) (distinct {old_swap} {new_swap})))','(check-sat)','(pop)']
# Negative control: no omission check at all would incorrectly reject a
# real single additional code unit; and two adjacent mismatches need swap.
lines += ['(push)','(assert (= a0 b0))','(assert (= a1 b1))','(assert (distinct a2 b1))','(check-sat)','(pop)', '(push)','(assert (distinct a0 b0))','(assert (distinct a1 b1))','(assert (distinct a0 b1))','(check-sat)','(pop)']
result=run(['z3','-in'],input='\n'.join(lines)+'\n',text=True,capture_output=True,check=True)
actual=result.stdout.splitlines(); expected=['unsat']*25+['sat']*2
if actual!=expected: raise SystemExit(result.stdout+result.stderr)
print('25 bounded symbolic lengths/classifications UNSAT; 2 deliberately incomplete rule controls SAT')
