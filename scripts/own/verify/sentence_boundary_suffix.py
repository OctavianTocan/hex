#!/usr/bin/env python3
'''Bounded suffix index equivalence under whitespace/newline/quote/mark/other categories.
Concrete source bodies replayed on UTF16 and synthetic windows; this abstracts characters
by the exact predicates the two implementations consult.'''
from subprocess import run
lines=['(set-logic QF_LIA)']
# 0=other, 1=non-newline whitespace, 2=newline, 3=closing quote, 4=sentence mark
for i in range(16):lines += [f'(declare-const c{i} Int)',f'(assert (and (>= c{i} 0) (<= c{i} 4)))']
checks=0
for n in range(17):
    lines+=['(push)']
    # Old suffix slices represented as their resulting lengths; rightmost nontrimmed is retained.
    oldSpace='0'
    for i in range(n):oldSpace=f'(ite (distinct c{i} 1) {i+1} {oldSpace})'
    def atLast(index,category):
        return '(or '+' '.join(['false']+[f'(and (= {index} {i+1}) (= c{i} {category}))' for i in range(n)])+')'
    lines.append(f'(define-fun oldSpace () Int {oldSpace})')
    oldQuotes='0'
    for i in range(n):oldQuotes=f'(ite (and (<= {i+1} oldSpace) (distinct c{i} 3)) {i+1} {oldQuotes})'
    lines.append(f'(define-fun oldQuotes () Int {oldQuotes})')
    # Actual new backward scans: one conditional step per possible suffix character.
    newSpace=str(n)
    for j in range(n):
        step=f'(ite {atLast(newSpace,1)} (- {newSpace} 1) {newSpace})'
        lines.append(f'(define-fun s{j} () Int {step})');newSpace=f's{j}'
    newQuote=newSpace
    for j in range(n):
        step=f'(ite {atLast(newQuote,3)} (- {newQuote} 1) {newQuote})'
        lines.append(f'(define-fun q{j} () Int {step})');newQuote=f'q{j}'
    def result(space,quote):
        return 'true' if n==0 else f'(or (= c{n-1} 2) (and (= c{n-1} 1) (or (= {space} 0) {atLast(space,2)} {atLast(quote,4)})))'
    lines += [f'(assert (distinct {result("oldSpace","oldQuotes")} {result(newSpace,newQuote)}))','(check-sat)','(pop)'];checks+=1
# Negative: punctuation preceding a quote and whitespace is a boundary only after quote trim.
lines+=['(push)','(assert (= c0 4))','(assert (= c1 3))','(assert (= c2 1))','(assert (distinct (= c0 4) (= c1 4)))','(check-sat)','(pop)']
result=run(['z3','-in'],input='\n'.join(lines)+'\n',text=True,capture_output=True,check=True)
if result.stdout.splitlines()!=['unsat']*checks+['sat']:raise SystemExit(result.stdout+result.stderr)
print(f'{checks} bounded suffix outcome equivalence obligations UNSAT; 1 missing-quote-trim negative SAT')
